package eu.kanade.presentation.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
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
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource

// KMK -->
@Composable
fun OrganizeChapterDialog(
    split: Boolean,
    pageCount: Int,
    currentPage: Int,
    chapterTitle: String,
    starts: String,
    onStartsChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSplit: (List<Int>, Int) -> Unit,
    onExtract: (String) -> Unit,
) {
    var first by rememberSaveable { mutableStateOf("1") }
    var title by rememberSaveable { mutableStateOf(chapterTitle) }
    val cuts = starts.split(',', ' ', '\n').filter { it.isNotBlank() }.map { it.toIntOrNull() }
    val firstNumber = first.toIntOrNull()
    val validCuts = cuts.isNotEmpty() && cuts.all { it != null && it in 2..pageCount } &&
        cuts.filterNotNull().let { it == it.distinct().sorted() }
    val validSplit = validCuts && firstNumber != null && firstNumber in 0..Int.MAX_VALUE - cuts.size
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (split) KMR.strings.nessu_split_chapter else KMR.strings.nessu_extract_chapter))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (split) {
                    Text(stringResource(KMR.strings.nessu_split_chapter_hint, pageCount))
                    OutlinedTextField(
                        value = starts,
                        onValueChange = onStartsChange,
                        label = { Text(stringResource(KMR.strings.nessu_split_start_pages)) },
                        isError = starts.isNotBlank() && !validCuts,
                        singleLine = true,
                    )
                    if (currentPage in 2..pageCount) {
                        TextButton(onClick = {
                            onStartsChange((cuts.filterNotNull() + currentPage).distinct().sorted().joinToString(", "))
                        }) {
                            Text(stringResource(KMR.strings.nessu_split_use_page, currentPage))
                        }
                    }
                    OutlinedTextField(
                        value = first,
                        onValueChange = { first = it },
                        label = { Text(stringResource(KMR.strings.nessu_split_first_number)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                } else {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(KMR.strings.nessu_extract_title)) },
                        singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (split) firstNumber?.let { onSplit(cuts.filterNotNull(), it) } else onExtract(title.trim())
                },
                enabled = if (split) validSplit else title.isNotBlank(),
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
