package eu.kanade.presentation.manga.components

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import eu.kanade.domain.chapter.interactor.ChapterCbzFiles
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

// KMK -->
@Composable
fun ChapterCbzDialog(chapter: Chapter, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val files = remember { Injekt.get<ChapterCbzFiles>() }
    var canShare by remember { mutableStateOf(false) }
    var hasTranslation by remember { mutableStateOf(false) }
    var translationSelected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    // KMK -->
    var confirmDelete by remember { mutableStateOf(false) }
    // KMK <--

    suspend fun refreshTranslation() {
        val (exists, selected) = withIOContext {
            files.hasTranslation(chapter) to (files.selectedTranslation(chapter) != null)
        }
        hasTranslation = exists
        translationSelected = selected
    }

    fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(chapter.id) {
        refreshTranslation()
        canShare = files.canShareOriginal(chapter)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runAction {
                if (!files.importTranslation(chapter, uri)) context.toast(KMR.strings.nessu_cbz_original_retained)
                refreshTranslation()
            }
        }
    }

    // KMK -->
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(KMR.strings.nessu_cbz_delete_translation)) },
            text = { Text(stringResource(KMR.strings.nessu_cbz_delete_confirmation)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    runAction {
                        Injekt.get<DownloadManager>().deleteTranslation(chapter)
                        refreshTranslation()
                    }
                }) { Text(stringResource(MR.strings.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
        return
    }
    // KMK <--

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(KMR.strings.nessu_chapter_cbz)) },
        text = {
            Column {
                if (canShare) {
                    TextButton(enabled = !busy, onClick = {
                        runAction {
                            val uri = files.shareOriginal(chapter)
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "application/vnd.comicbook+zip"
                                clipData = ClipData.newRawUri("CBZ", uri)
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(send, null))
                        }
                    }) { Text(stringResource(KMR.strings.nessu_cbz_share)) }
                }
                TextButton(enabled = !busy, onClick = { picker.launch(arrayOf("*/*")) }) {
                    Text(stringResource(KMR.strings.nessu_cbz_import))
                }
                if (hasTranslation) {
                    TextButton(enabled = !busy, onClick = {
                        runAction {
                            files.selectTranslation(chapter, !translationSelected)
                            refreshTranslation()
                        }
                    }) {
                        Text(
                            stringResource(
                                if (translationSelected) KMR.strings.nessu_cbz_use_original else KMR.strings.nessu_cbz_use_translation,
                            ),
                        )
                    }
                    // KMK -->
                    TextButton(enabled = !busy, onClick = { confirmDelete = true }) {
                        Text(stringResource(KMR.strings.nessu_cbz_delete_translation))
                    }
                    // KMK <--
                }
                if (error) Text(stringResource(KMR.strings.nessu_cbz_error))
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(MR.strings.action_ok)) }
        },
    )
}
// KMK <--
