package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

// KMK -->
@Composable
fun ChapterVisibilityDialog(
    chapters: List<Chapter>,
    entryTitles: Map<Long, String>,
    visibleIds: Set<Long>,
    onDismiss: () -> Unit,
    onSave: (Set<Long>) -> Unit,
) {
    var changes by rememberSaveable { mutableStateOf(longArrayOf()) }
    val changedIds = changes.toSet()
    AlertDialog(
        title = { Text(stringResource(KMR.strings.nessu_chapter_visibility)) },
        onDismissRequest = onDismiss,
        text = {
            if (chapters.isEmpty()) {
                Text(stringResource(KMR.strings.nessu_chapter_visibility_empty))
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 440.dp)) {
                    items(chapters, key = { it.id }) { chapter ->
                        val checked = (chapter.id in visibleIds) xor (chapter.id in changedIds)
                        val details = listOfNotNull(
                            entryTitles[chapter.mangaId]?.takeIf { it.isNotBlank() },
                            chapter.scanlator?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        ListItem(
                            headlineContent = { Text(chapter.displayName) },
                            supportingContent = if (details.isEmpty()) {
                                null
                            } else {
                                { Text(details) }
                            },
                            leadingContent = { Checkbox(checked = checked, onCheckedChange = null) },
                            modifier = Modifier.toggleable(
                                value = checked,
                                role = Role.Checkbox,
                                onValueChange = {
                                    changes = if (chapter.id in changedIds) {
                                        changes.filterNot { it == chapter.id }.toLongArray()
                                    } else {
                                        changes + chapter.id
                                    }
                                },
                            ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave((visibleIds - changedIds) + (changedIds - visibleIds)) },
                enabled = changedIds.isNotEmpty(),
            ) {
                Text(stringResource(MR.strings.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
// KMK <--
