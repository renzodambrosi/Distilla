package io.github.renzodambrosi.distilla.core

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** An element around a paragraph (or the paragraph itself) and the CSS selectors that pick it. */
data class InspectedLevel(val tag: String, val selectors: List<String>)

/** One paragraph of the page as shown by the inspector. */
data class InspectedBlock(
    val index: Int,
    val text: String,
    /** The element holding the text: its id, its classes, and "tag inside its container". */
    val own: InspectedLevel,
    /** Its containers that can be picked, from the closest to the outermost. */
    val parents: List<InspectedLevel>,
)

/** The selectors collected by the user in the inspector. */
data class InspectorPicks(
    val xpath: String = "",
    val include: List<String> = emptyList(),
    val exclude: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = xpath.isBlank() && include.isEmpty() && exclude.isEmpty()

    /** Adds [selector] to one of the two lists, or takes it away if it is already there. */
    fun toggle(selector: String, asExclude: Boolean): InspectorPicks {
        val wasThere = selector in if (asExclude) exclude else include
        val cleared = remove(selector)
        return when {
            wasThere -> cleared
            asExclude -> cleared.copy(exclude = cleared.exclude + selector)
            else -> cleared.copy(include = cleared.include + selector)
        }
    }

    fun remove(selector: String) = copy(include = include - selector, exclude = exclude - selector)

    /** [base] with the collected selectors. */
    fun applyTo(base: SiteRule): SiteRule = base.copy(
        xpath = xpath,
        include = include.joinToString(", "),
        exclude = exclude.joinToString(", "),
        order = when {
            // The rule already used both filters: its order was a choice
            base.include.isNotBlank() && base.exclude.isNotBlank() -> base.order
            // What the user excludes must go away, wherever it is
            include.isNotEmpty() && exclude.isNotEmpty() -> FilterOrder.EXCLUDE_FIRST
            else -> base.order
        },
    )

    companion object {
        fun of(rule: SiteRule) = InspectorPicks(
            rule.xpath.trim(), PageInspector.splitSelectors(rule.include), PageInspector.splitSelectors(rule.exclude),
        )
    }
}

/**
 * Lists all the text of a page, paragraph by paragraph, with the ids and classes that
 * can pick each one: the user collects them to build a site rule.
 */
object PageInspector {

    /** [doc] has its text elements marked with [MARK], to find them again in [taken]. */
    class Page(internal val doc: Document, val blocks: List<InspectedBlock>, internal val byMark: List<List<Int>>)

    private const val MARK = "data-distilla-block"

    /** No readable text inside: same elements the text renderer ignores. */
    private val SKIP = setOf(
        "script", "style", "noscript", "iframe", "svg", "canvas", "video", "audio", "button",
        "input", "select", "textarea", "template", "object", "embed", "head",
    )
    private val BLOCK = setOf(
        "p", "h1", "h2", "h3", "h4", "h5", "h6", "div", "section", "article", "main", "header", "footer",
        "nav", "aside", "figure", "figcaption", "blockquote", "pre", "ul", "ol", "li", "dl", "dt", "dd",
        "table", "thead", "tbody", "tfoot", "tr", "td", "th", "caption", "form", "fieldset", "address",
        "details", "summary", "center", "hr",
    )
    /** Containers worth picking by tag even without id and classes. */
    private val NAMED_TAGS = setOf("article", "main", "header", "footer", "nav", "aside")
    /** Names usable in a selector as they are (others, e.g. "md:flex", would need escaping). */
    private val PLAIN_NAME = Regex("-?[A-Za-z_][A-Za-z0-9_-]*")
    /** Names with long numbers usually change from one story to the next. */
    private val DYNAMIC = Regex("\\d{3,}")

    fun inspect(doc: Document): Page {
        val blocks = mutableListOf<InspectedBlock>()
        val byMark = mutableListOf<List<Int>>()

        fun visit(e: Element) {
            val mine = mutableListOf<Int>()
            val run = StringBuilder()
            fun flush() {
                val text = TextRenderer.normalizePlain(run.toString())
                run.setLength(0)
                if (text.none { it.isLetterOrDigit() }) return
                mine += blocks.size
                blocks += InspectedBlock(blocks.size, text, ownLevel(e), parentLevels(e))
            }
            for (child in e.childNodes()) {
                if (child is Element && child.normalName() in SKIP) continue
                if (child is Element && hasBlocks(child)) { flush(); visit(child) } else inlineText(child, run)
            }
            flush()
            if (mine.isNotEmpty()) {
                e.attr(MARK, byMark.size.toString())
                byMark += mine
            }
        }
        doc.body()?.let(::visit)
        return Page(doc, blocks, byMark)
    }

    /** The paragraphs [rule] would take: runs the real extraction, so it can't disagree with it. */
    fun taken(page: Page, rule: SiteRule): Set<Int> {
        if (!rule.hasSelection) return emptySet()
        return runCatching {
            ArticleExtractor.selectWithRule(page.doc, rule)
                .flatMap { it.select("[$MARK]") }
                .flatMap { page.byMark[it.attr(MARK).toInt()] }
                .toSet()
        }.getOrDefault(emptySet())
    }

    /**
     * Where the story seems to begin, so the list can open there instead of on menus and
     * cookie notices: what [rule] takes, else the block found by automatic detection.
     */
    fun storyStart(page: Page, rule: SiteRule): Int = taken(page, rule).minOrNull()
        ?: ArticleExtractor.extract(page.doc, "", null).suggestedXpath
            ?.let { taken(page, SiteRule(pattern = "", xpath = it)).minOrNull() }
        ?: 0

    /** Splits a selector list at its commas, leaving alone those inside brackets or quotes. */
    fun splitSelectors(css: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var depth = 0
        var quote: Char? = null
        for (c in css) {
            when {
                quote != null -> if (c == quote) quote = null
                c == '"' || c == '\'' -> quote = c
                c == '(' || c == '[' -> depth++
                c == ')' || c == ']' -> depth--
            }
            if (c == ',' && depth <= 0 && quote == null) { out += cur.toString(); cur.setLength(0) } else cur.append(c)
        }
        out += cur.toString()
        return out.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    private fun hasBlocks(e: Element): Boolean =
        e.normalName() in BLOCK || e.children().any { it.normalName() !in SKIP && hasBlocks(it) }

    private fun inlineText(node: Node, sb: StringBuilder) {
        when (node) {
            is TextNode -> sb.append(node.text())
            is Element -> when (node.normalName()) {
                in SKIP -> Unit
                "br" -> sb.append('\n')
                else -> node.childNodes().forEach { inlineText(it, sb) }
            }
        }
    }

    /** "#id" and ".class" of the element; the ones that look tied to a single story come last. */
    private fun names(e: Element): List<String> = buildList {
        if (PLAIN_NAME.matches(e.id())) add("#" + e.id())
        e.classNames().filter(PLAIN_NAME::matches).forEach { add(".$it") }
    }.sortedBy { DYNAMIC.containsMatchIn(it) }

    private fun containers(e: Element): Sequence<Element> =
        generateSequence(e.parent()) { it.parent() }.takeWhile { it.normalName() != "body" && it.normalName() != "html" }

    private fun ownLevel(e: Element): InspectedLevel {
        val tag = e.normalName()
        if (tag == "body") return InspectedLevel(tag, emptyList())
        // All the elements of this kind in the closest container with a stable name
        val container = containers(e).firstNotNullOfOrNull { c ->
            names(c).firstOrNull { !DYNAMIC.containsMatchIn(it) } ?: c.normalName().takeIf { it in NAMED_TAGS }
        }
        return InspectedLevel(tag, names(e) + if (container != null) "$container $tag" else tag)
    }

    private fun parentLevels(e: Element): List<InspectedLevel> = containers(e).mapNotNull { c ->
        val tag = c.normalName()
        val selectors = names(c) + listOfNotNull(tag.takeIf { it in NAMED_TAGS })
        if (selectors.isEmpty()) null else InspectedLevel(tag, selectors)
    }.toList()
}
