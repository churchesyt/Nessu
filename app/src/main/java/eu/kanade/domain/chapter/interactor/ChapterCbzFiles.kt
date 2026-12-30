package eu.kanade.domain.chapter.interactor

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.util.storage.getUriCompat
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.slice
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.service.SourceManager
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

// KMK -->
class ChapterCbzFiles(
    private val context: Context,
    private val downloadProvider: DownloadProvider,
    private val mangaRepository: MangaRepository,
    private val sourceManager: SourceManager,
) {
    fun hasTranslation(chapter: Chapter): Boolean = translation(chapter).isFile

    fun selectedTranslation(chapter: Chapter): File? =
        translation(chapter).takeIf { it.isFile && !originalMarker(chapter).exists() }

    // KMK -->
    suspend fun deleteTranslation(chapter: Chapter): Boolean = withIOContext {
        Files.deleteIfExists(translation(chapter).toPath()).also {
            originalMarker(chapter).delete()
        }
    }
    // KMK <--

    suspend fun selectTranslation(chapter: Chapter, enabled: Boolean) = withIOContext {
        val marker = originalMarker(chapter)
        if (enabled) {
            check(hasTranslation(chapter))
            check(!marker.exists() || marker.delete())
        } else {
            check(marker.exists() || marker.createNewFile())
        }
    }

    suspend fun importTranslation(chapter: Chapter, uri: Uri) = withIOContext {
        val target = translation(chapter)
        target.parentFile!!.mkdirs()
        val temporary = File.createTempFile("cbz-", ".tmp", target.parentFile)
        try {
            checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                temporary.outputStream().use { input.copyTo(it) }
            }
            validateCbz(temporary)
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            selectTranslation(chapter, enabled = true)
            deleteImportedOriginal(context, uri)
        } finally {
            temporary.delete()
        }
    }

    suspend fun shareOriginal(chapter: Chapter): Uri = withIOContext {
        val download = checkNotNull(findOriginal(chapter))
        val name = if (download.isFile) {
            checkNotNull(download.name)
        } else {
            "${checkNotNull(download.name)}.cbz"
        }
        val folder = File(context.cacheDir, "shared_cbz")
        folder.mkdirs()
        val now = System.currentTimeMillis()
        folder.listFiles().orEmpty().filter { now - it.lastModified() > 24 * 60 * 60 * 1000L }.forEach { it.deleteRecursively() }
        val exportDirectory = Files.createTempDirectory(folder.toPath(), "export-").toFile()
        val file = File(exportDirectory, File(name).name)
        try {
            if (download.isFile) {
                check(name.endsWith(".cbz", ignoreCase = true))
                download.openInputStream().use { input -> file.outputStream().use { input.copyTo(it) } }
            } else {
                val images = download.listFiles().orEmpty()
                    .filter { it.isFile && ImageUtil.isImage(it.name) { it.openInputStream() } }
                    .sortedBy { it.name }
                check(images.isNotEmpty())
                ZipOutputStream(file.outputStream().buffered()).use { output ->
                    images.forEach { image ->
                        output.putNextEntry(ZipEntry(checkNotNull(image.name)))
                        image.openInputStream().use { it.copyTo(output) }
                        output.closeEntry()
                    }
                }
            }
            file.getUriCompat(context)
        } catch (error: Throwable) {
            file.delete()
            exportDirectory.delete()
            throw error
        }
    }

    suspend fun canShareOriginal(chapter: Chapter): Boolean = withIOContext {
        findOriginal(chapter)?.let { it.isDirectory || it.name?.endsWith(".cbz", ignoreCase = true) == true } == true
    }

    private suspend fun findOriginal(chapter: Chapter): UniFile? {
        if (chapter.slice != null) return null
        val manga = mangaRepository.getMangaById(chapter.mangaId)
        val source = sourceManager.getOrStub(manga.source)
        return downloadProvider.findChapterDir(chapter.name, chapter.scanlator, chapter.url, manga.ogTitle, source)
    }

    private fun translation(chapter: Chapter): File = File(
        context.filesDir,
        "chapter_translations/${chapter.mangaId}-${chapter.id}-${chapter.url.hashCode()}.cbz",
    )

    private fun originalMarker(chapter: Chapter): File = File("${translation(chapter).path}.original")

    companion object {
        fun deleteImportedOriginal(context: Context, uri: Uri): Boolean = runCatching {
            DocumentsContract.isDocumentUri(context, uri) && DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)

        fun validateCbz(file: File) {
            ZipFile(file).use { archive ->
                check(
                    archive.entries().asSequence().any { entry ->
                        !entry.isDirectory && ImageUtil.findImageType { archive.getInputStream(entry) } != null
                    },
                )
            }
        }
    }
}
// KMK <--
