package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

// KMK -->
@Composable
fun EditChapterDialog(
    chapter: Chapter,
    originalEntryTitle: String?,
    allowRange: Boolean,
    onDismiss: () -> Unit,
    onSave: (String?, Double?, Double?) -> Unit,
) {
    var name by rememberSaveable(chapter.id) { mutableStateOf(chapter.customName.orEmpty()) }
    var number by rememberSaveable(chapter.id) {
        mutableStateOf(
            listOfNotNull(chapter.customNumber, chapter.customNumberEnd).joinToString("-"),
        )
    }
    val parts = number.trim().replace(',', '.').replace('–', '-').split('-', limit = 2)
    val parsedNumber = parts[0].trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    val parsedEnd = parts.getOrNull(1)?.trim()?.toDoubleOrNull()
    val invalidNumber = number.isNotBlank() && (
        parsedNumber == null ||
            (parts.size == 2 && (!allowRange || parsedEnd == null || !parsedEnd.isFinite() || parsedEnd <= parsedNumber))
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(KMR.strings.nessu_edit_chapter)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(KMR.strings.nessu_chapter_name)) },
                    placeholder = { Text(chapter.name) },
                    trailingIcon = originalEntryTitle?.let { title ->
                        {
                            IconButton(onClick = { name = title }) {
                                Icon(
                                    Icons.Outlined.ContentCopy,
                                    contentDescription = stringResource(KMR.strings.nessu_chapter_use_entry_title),
                                )
                            }
                        }
                    },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = number,
                    onValueChange = { number = it },
                    label = { Text(stringResource(KMR.strings.nessu_chapter_number)) },
                    supportingText = {
                        Text(
                            stringResource(
                                if (allowRange) KMR.strings.nessu_chapter_range_hint else KMR.strings.nessu_chapter_number_hint,
                            ),
                        )
                    },
                    isError = invalidNumber,
                    keyboardOptions = KeyboardOptions(keyboardType = if (allowRange) KeyboardType.Text else KeyboardType.Decimal),
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim().ifEmpty { null }, parsedNumber, parsedEnd) },
                enabled = !invalidNumber,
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
