@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package io.github.renzodambrosi.distilla.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.renzodambrosi.distilla.R
import io.github.renzodambrosi.distilla.core.InspectedBlock
import io.github.renzodambrosi.distilla.core.InspectedLevel
import io.github.renzodambrosi.distilla.core.InspectorPicks

/**
 * All the text of a page with the ids and classes of each paragraph. The user taps them
 * to collect what the rule must include or exclude; the paragraphs the rule would take
 * are highlighted at every tap. "Create rule" opens the editor already filled in.
 */
@Composable
fun InspectorScreen(vm: MainViewModel) {
    val state by vm.inspector.collectAsStateWithLifecycle()
    val picks by vm.picks.collectAsStateWithLifecycle()
    val taken by vm.taken.collectAsStateWithLifecycle()
    var excluding by rememberSaveable { mutableStateOf(false) }
    BackHandler(onBack = vm::closeInspector)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.inspector_title)) },
                navigationIcon = {
                    IconButton(onClick = vm::closeInspector) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        bottomBar = {
            (state as? InspectorState.Loaded)?.let { s ->
                PicksBar(picks, taken.size, s.page.blocks.size, vm)
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (val s = state) {
                InspectorState.Idle -> Unit
                is InspectorState.Loading -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    if (s.withBrowser) {
                        Text(stringResource(R.string.loading_browser), textAlign = TextAlign.Center)
                        Spacer(Modifier.height(8.dp))
                    }
                    Text(
                        s.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                    )
                }
                is InspectorState.Failed -> Column(
                    Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.cannot_read), style = MaterialTheme.typography.titleMedium)
                    Text(s.message)
                    Text(s.url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { vm.reloadInspector() }) { Text(stringResource(R.string.retry)) }
                }
                is InspectorState.NeedsVerification -> key(s.url) {
                    VerifyView(s.url, s.host, s.userAgent, onPassed = vm::inspectorVerified)
                }
                is InspectorState.Loaded -> LazyColumn(
                    Modifier.fillMaxSize(),
                    // Two items come before the paragraphs: the hint and the include / exclude switch.
                    // Opening one item earlier keeps the first paragraph clear of the sticky switch.
                    state = key(s.page) { rememberLazyListState(if (s.start == 0) 0 else s.start + 1) },
                ) {
                    item {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.inspector_hint), style = MaterialTheme.typography.bodyMedium)
                            if (!s.withBrowser) {
                                OutlinedButton(onClick = { vm.reloadInspector(withBrowser = true) }) {
                                    Text(stringResource(R.string.inspector_browser))
                                }
                            }
                        }
                    }
                    stickyHeader {
                        Surface(Modifier.fillMaxWidth()) {
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                                SegmentedButton(
                                    selected = !excluding,
                                    onClick = { excluding = false },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                                ) { Text(stringResource(R.string.inspector_include)) }
                                SegmentedButton(
                                    selected = excluding,
                                    onClick = { excluding = true },
                                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                                ) { Text(stringResource(R.string.inspector_exclude)) }
                            }
                        }
                    }
                    items(s.page.blocks, key = { it.index }) { block ->
                        BlockRow(block, block.index in taken, picks) { vm.togglePick(it, excluding) }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun BlockRow(block: InspectedBlock, taken: Boolean, picks: InspectorPicks, onPick: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Surface(
        color = if (taken) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            // Tapping the text shows all of it, and the containers around it
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
                Text(
                    block.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(R.string.inspector_containers),
                )
            }
            LevelRow(block.own, picks, onPick)
            if (expanded && block.parents.isNotEmpty()) {
                Text(
                    stringResource(R.string.inspector_containers),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                block.parents.forEach { LevelRow(it, picks, onPick) }
            }
        }
    }
}

/** An element: its tag, then one chip for each selector that picks it. */
@Composable
private fun LevelRow(level: InspectedLevel, picks: InspectorPicks, onPick: (String) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "<${level.tag}>",
            modifier = Modifier.align(Alignment.CenterVertically),
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        level.selectors.forEach { selector ->
            val excluded = selector in picks.exclude
            FilterChip(
                selected = excluded || selector in picks.include,
                onClick = { onPick(selector) },
                label = { SelectorText(selector) },
                colors = if (excluded) FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                ) else FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

@Composable
private fun SelectorText(selector: String) = Text(
    selector,
    fontFamily = FontFamily.Monospace,
    style = MaterialTheme.typography.labelMedium,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/** What has been collected so far (tap to take away) and the button that makes the rule. */
@Composable
private fun PicksBar(picks: InspectorPicks, taken: Int, total: Int, vm: MainViewModel) {
    Surface(tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp)) {
            if (!picks.isEmpty) {
                LazyRow(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (picks.xpath.isNotBlank()) {
                        item { PickChip("XPath " + picks.xpath, excluded = false) { vm.clearPickedXpath() } }
                    }
                    items(picks.include) { PickChip(it, excluded = false) { vm.removePick(it) } }
                    items(picks.exclude) { PickChip(it, excluded = true) { vm.removePick(it) } }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (picks.isEmpty) stringResource(R.string.inspector_none)
                    else stringResource(R.string.inspector_taken, taken, total),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = vm::ruleFromPicks, enabled = !picks.isEmpty) {
                    Text(stringResource(R.string.inspector_done))
                }
            }
        }
    }
}

@Composable
private fun PickChip(text: String, excluded: Boolean, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { SelectorText(text) },
        trailingIcon = {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.inspector_remove), Modifier.size(16.dp))
        },
        colors = if (excluded) InputChipDefaults.inputChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
            selectedTrailingIconColor = MaterialTheme.colorScheme.onErrorContainer,
        ) else InputChipDefaults.inputChipColors(),
    )
}
