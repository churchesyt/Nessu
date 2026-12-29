package eu.kanade.tachiyomi.ui.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hippo.unifile.UniFile
import eu.kanade.domain.chapter.interactor.ChapterCbzFiles
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.storage.DiskUtil
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.i18n.MR
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.source.local.LocalSource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File

// KMK -->
@Composable
internal fun CreateManualEntryDialog(onDismiss: () -> Unit, onCreated: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var artist by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var genres by rememberSaveable { mutableStateOf("") }
    var cover by rememberSaveable { mutableStateOf<Uri?>(null) }
    var status by rememberSaveable { mutableStateOf(SManga.UNKNOWN) }
    var selectStatus by remember { mutableStateOf(false) }
    var archives by remember { mutableStateOf(emptyList<Uri>()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) cover = it }
    val archivePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { archives = it }
    val statuses = mapOf(
        SManga.UNKNOWN to MR.strings.unknown,
        SManga.ONGOING to MR.strings.ongoing,
        SManga.COMPLETED to MR.strings.completed,
        SManga.ON_HIATUS to MR.strings.on_hiatus,
        SManga.CANCELLED to MR.strings.cancelled,
    )
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(KMR.strings.nessu_manual_entry)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), enabled = !busy, label = {
                    Text(stringResource(KMR.strings.nessu_manual_title))
                }, singleLine = true)
                OutlinedTextField(author, { author = it }, Modifier.fillMaxWidth(), enabled = !busy, label = {
                    Text(stringResource(KMR.strings.nessu_manual_author))
                }, singleLine = true)
                OutlinedTextField(artist, { artist = it }, Modifier.fillMaxWidth(), enabled = !busy, label = {
                    Text(stringResource(KMR.strings.nessu_manual_artist))
                }, singleLine = true)
                OutlinedTextField(genres, { genres = it }, Modifier.fillMaxWidth(), enabled = !busy, label = {
                    Text(stringResource(KMR.strings.nessu_manual_genres))
                }, singleLine = true)
                OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), enabled = !busy, label = {
                    Text(stringResource(KMR.strings.nessu_manual_description))
                })
                Column {
                    TextButton(enabled = !busy, onClick = { selectStatus = true }) {
                        Text(stringResource(statuses.getValue(status)))
                    }
                    DropdownMenu(expanded = selectStatus, onDismissRequest = { selectStatus = false }) {
                        statuses.forEach { (value, label) ->
                            DropdownMenuItem(
                                text = { Text(stringResource(label)) },
                                onClick = {
                                    status = value
                                    selectStatus = false
                                },
                            )
                        }
                    }
                }
                TextButton(enabled = !busy, onClick = { coverPicker.launch(arrayOf("image/*")) }) {
                    Text(stringResource(KMR.strings.nessu_manual_cover))
                }
                if (cover != null) Text(stringResource(KMR.strings.nessu_manual_cover_selected))
                TextButton(enabled = !busy, onClick = { archivePicker.launch(arrayOf("*/*")) }) {
                    Text(stringResource(KMR.strings.nessu_manual_chapters, archives.size))
                }
                if (error) Text(stringResource(KMR.strings.nessu_manual_entry_error))
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && title.trim().trim('.').isNotBlank(),
                onClick = {
                    busy = true
                    error = false
                    val entry = Manga.create().copy(
                        source = LocalSource.ID,
                        ogTitle = title.trim(),
                        ogAuthor = author.trim().ifBlank { null },
                        ogArtist = artist.trim().ifBlank { null },
                        ogGenre = genres.split(',').map(String::trim).filter(String::isNotBlank).distinct(),
                        ogDescription = description.trim().ifBlank { null },
                        ogStatus = status.toLong(),
                        favorite = true,
                        initialized = true,
                        dateAdded = System.currentTimeMillis(),
                    )
                    scope.launch {
                        try {
                            val (id, originalsRemoved) = saveManualEntry(context, entry, cover, archives)
                            if (!originalsRemoved) context.toast(KMR.strings.nessu_cbz_original_retained)
                            onCreated(id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            error = true
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(stringResource(MR.strings.action_save)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

private val manualEntryLock = Mutex()

private suspend fun saveManualEntry(context: Context, entry: Manga, cover: Uri?, archives: List<Uri>): Pair<Long, Boolean> = withIOContext {
    val id = manualEntryLock.withLock {
        val name = DiskUtil.buildValidFilename(entry.ogTitle)
        require(name.isNotBlank() && name != "." && name != "..")
        val repository = Injekt.get<MangaRepository>()
        val base = checkNotNull(Injekt.get<StorageManager>().getLocalSourceDirectory())
        check(checkNotNull(base.listFiles()).none { it.name.equals(name, ignoreCase = true) })
        check(repository.getMangaByUrlAndSourceId(name, LocalSource.ID) == null)
        val folder = checkNotNull(base.createDirectory(name))
        check(folder.name == name && checkNotNull(folder.listFiles()).isEmpty())
        val created = mutableListOf<UniFile>()
        fun createFile(filename: String): UniFile = checkNotNull(folder.createFile(filename)).also {
            created.add(it)
            check(it.name == filename)
        }
        val resolver = context.contentResolver
        var saved = false
        try {
            val thumbnail = cover?.let { uri ->
                val file = createFile("cover.jpg")
                checkNotNull(resolver.openInputStream(uri)).use { input ->
                    file.openOutputStream().use { output -> check(input.copyTo(output) > 0) }
                }
                file.uri.toString()
            }
            for (uri in archives) {
                val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }.orEmpty()
                require(displayName.endsWith(".cbz", ignoreCase = true))
                val filename = DiskUtil.buildValidFilename(displayName.substringBeforeLast('.')) + ".cbz"
                check(folder.findFile(filename) == null)
                val temp = File.createTempFile("manual-chapter-", ".cbz", context.cacheDir)
                try {
                    checkNotNull(resolver.openInputStream(uri)).use { input -> temp.outputStream().use { input.copyTo(it) } }
                    ChapterCbzFiles.validateCbz(temp)
                    val file = createFile(filename)
                    val copied = temp.inputStream().use { input -> file.openOutputStream().use { input.copyTo(it) } }
                    check(copied == temp.length())
                } finally {
                    temp.delete()
                }
            }
            val manga = entry.copy(url = name, ogThumbnailUrl = thumbnail)
            (Injekt.get<SourceManager>().get(LocalSource.ID) as LocalSource).updateMangaInfo(manga.toSManga())
            folder.findFile("ComicInfo.xml")?.let(created::add)
            repository.insertNetworkManga(listOf(manga)).single().id.also { saved = true }
        } finally {
            if (!saved) {
                created.asReversed().forEach { it.delete() }
                if (folder.listFiles()?.isEmpty() == true) folder.delete()
            }
        }
    }
    val originalsRemoved = archives.distinct().map { ChapterCbzFiles.deleteImportedOriginal(context, it) }.all { it }
    id to originalsRemoved
}
// KMK <--
