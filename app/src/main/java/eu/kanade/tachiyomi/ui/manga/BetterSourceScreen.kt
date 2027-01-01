package eu.kanade.tachiyomi.ui.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.source.online.HttpSource
import mihon.feature.migration.dialog.MigrateMangaDialog
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

// KMK -->
data class BetterSourceScreen(private val mangaId: Long) : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val model = rememberScreenModel { BetterSourceScreenModel(mangaId) }
        val state by model.state.collectAsState()
        var showSources by remember { mutableStateOf(false) }
        if (showSources) {
            BetterSourceSelectionDialog(
                sources = state.sources,
                pinnedIds = state.pinnedIds,
                selectedIds = state.selectedIds,
                onDismiss = { showSources = false },
                onApply = {
                    model.selectSources(it)
                    showSources = false
                },
            )
        }
        val sourceManga = state.original
        val target = state.target
        if (sourceManga != null && target != null) {
            MigrateMangaDialog(
                current = sourceManga,
                target = target,
                onClickTitle = { navigator.push(MangaScreen(target.id)) },
                onDismissRequest = model::dismissMigration,
                onComplete = {
                    model.dismissMigration()
                    navigator.replace(MangaScreen(target.id))
                },
            )
        }

        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(KMR.strings.nessu_better_source),
                    navigateUp = { navigator.pop() },
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sourceManga?.let { Text(it.title, style = MaterialTheme.typography.titleMedium) }
                        if (state.loadingSources || state.searching) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (state.searching) {
                            Text(stringResource(KMR.strings.nessu_better_source_search_progress, state.scanned, state.total))
                        }
                        if (state.sources.isNotEmpty()) {
                            val canSelect = !state.searching && state.comparing == null && !state.opening && target == null
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(enabled = canSelect, onClick = { showSources = true }) {
                                    Text(
                                        stringResource(
                                            KMR.strings.nessu_better_source_selection_count,
                                            state.selectedIds.size,
                                            state.sources.size,
                                        ),
                                    )
                                }
                                Button(enabled = canSelect && state.selectedIds.isNotEmpty(), onClick = model::startSearch) {
                                    Text(stringResource(MR.strings.action_search))
                                }
                            }
                        }
                        val noSources = !state.loadingSources && state.sources.isEmpty()
                        val noMatches = !state.searching && state.hasSearched && state.candidates.isEmpty()
                        if (noSources || noMatches) {
                            Text(stringResource(KMR.strings.nessu_better_source_empty))
                        }
                        if (state.unavailable > 0) {
                            Text(stringResource(KMR.strings.nessu_better_source_unavailable, state.unavailable))
                        }
                        if (state.targetFailed) {
                            Text(stringResource(KMR.strings.nessu_better_source_migration_error), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                items(state.candidates, key = { "${it.source.id}:${it.manga.url}" }) { candidate ->
                    CandidateCard(
                        candidate = candidate,
                        comparison = state.comparisons[candidate.key],
                        comparing = state.comparing == candidate.key,
                        canCompare = state.comparing == null,
                        canMigrate = !state.opening && state.comparing == null,
                        onCompare = { model.compare(candidate) },
                        onReviewMigration = { model.prepareMigration(candidate) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BetterSourceSelectionDialog(
    sources: List<HttpSource>,
    pinnedIds: Set<Long>,
    selectedIds: Set<Long>,
    onDismiss: () -> Unit,
    onApply: (Set<Long>) -> Unit,
) {
    var checked by remember { mutableStateOf(selectedIds) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(KMR.strings.nessu_better_source_select_sources)) },
        text = {
            Column {
                Row {
                    TextButton(onClick = { checked = sources.mapTo(mutableSetOf()) { it.id } }) {
                        Text(stringResource(MR.strings.action_select_all))
                    }
                    TextButton(enabled = pinnedIds.isNotEmpty(), onClick = { checked = pinnedIds }) {
                        Text(stringResource(MR.strings.pinned_sources))
                    }
                    TextButton(onClick = { checked = emptySet() }) {
                        Text(stringResource(KMR.strings.nessu_better_source_clear_sources))
                    }
                }
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(sources, key = { it.id }) { source ->
                        val selected = source.id in checked
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = selected,
                                    role = Role.Checkbox,
                                    onValueChange = { checked = if (it) checked + source.id else checked - source.id },
                                )
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Checkbox(checked = selected, onCheckedChange = null)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(source.name)
                                Text(source.lang.uppercase(), style = MaterialTheme.typography.bodySmall)
                            }
                            if (source.id in pinnedIds) {
                                Text(stringResource(MR.strings.pinned_sources), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(checked) }) { Text(stringResource(MR.strings.action_apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
private fun CandidateCard(
    candidate: BetterSourceScreenModel.Candidate,
    comparison: BetterSourceScreenModel.Comparison?,
    comparing: Boolean,
    canCompare: Boolean,
    canMigrate: Boolean,
    onCompare: () -> Unit,
    onReviewMigration: () -> Unit,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AsyncImage(
                    model = candidate.manga.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(62.dp, 86.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(candidate.manga.title, style = MaterialTheme.typography.titleMedium)
                    Text("${candidate.source.name} ? ${candidate.source.lang.uppercase()}")
                }
            }
            if (comparing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (comparison != null) {
                ComparisonSummary(comparison)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (comparison == null) {
                    TextButton(enabled = canCompare, onClick = onCompare) {
                        Text(stringResource(KMR.strings.nessu_better_source_compare))
                    }
                }
                TextButton(enabled = canMigrate, onClick = onReviewMigration) {
                    Text(stringResource(KMR.strings.nessu_better_source_review_migration))
                }
            }
        }
    }
}

@Composable
private fun ComparisonSummary(comparison: BetterSourceScreenModel.Comparison) {
    val unavailable = stringResource(KMR.strings.nessu_better_source_unknown)
    Text(
        stringResource(
            KMR.strings.nessu_better_source_latest,
            comparison.originalLatest ?: unavailable,
            comparison.candidateLatest ?: unavailable,
        ),
    )
    Text(
        stringResource(
            KMR.strings.nessu_better_source_chapter_counts,
            comparison.originalCount?.toString() ?: unavailable,
            comparison.candidateCount?.toString() ?: unavailable,
        ),
    )
    val chapter = comparison.commonChapter
    if (chapter == null) {
        Text(stringResource(KMR.strings.nessu_better_source_no_common))
    } else if (comparison.originalWidths.isEmpty()) {
        Text(stringResource(KMR.strings.nessu_better_source_no_measurement, chapter.toString()))
    } else {
        Text(
            stringResource(
                KMR.strings.nessu_better_source_widths,
                chapter.toString(),
                comparison.originalWidths.joinToString(),
                comparison.candidateWidths.joinToString(),
            ),
        )
    }
}
// KMK <--
