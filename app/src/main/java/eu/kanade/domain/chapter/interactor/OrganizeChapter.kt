package eu.kanade.domain.chapter.interactor

import eu.kanade.tachiyomi.source.model.UpdateStrategy
import kotlinx.serialization.json.JsonObject
import tachiyomi.data.DatabaseHandler
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterSlice
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.chapter.model.asSplitOriginal
import tachiyomi.domain.chapter.model.clearSplitOriginal
import tachiyomi.domain.chapter.model.isSplitOriginal
import tachiyomi.domain.chapter.model.slice
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.repository.MangaRepository
import java.util.UUID

// KMK -->
class OrganizeChapter(
    private val database: DatabaseHandler,
    private val chapters: ChapterRepository,
    private val manga: MangaRepository,
) {
    suspend fun split(
        chapterId: Long,
        starts: List<Int>,
        pageCount: Int,
        firstNumber: Int,
        titleFor: (Int) -> String,
    ): Long = database.await(inTransaction = true) {
        require(starts.isNotEmpty() && starts == starts.distinct().sorted() && starts.all { it in 2..pageCount })
        require(firstNumber in 0..Int.MAX_VALUE - starts.size)
        val original = checkNotNull(chapters.getChapterById(chapterId))
        check(original.slice == null && !original.isSplitOriginal)
        val entry = manga.getMangaById(original.mangaId)
        val origin = ChapterSlice(entry.source, entry.url, entry.ogTitle, original.url, original.name, original.scanlator)
        val parts = (listOf(1) + starts + (pageCount + 1)).zipWithNext().mapIndexed { index, (start, end) ->
            val number = firstNumber + index
            newChapter(
                original,
                origin.copy(start = start - 1, endExclusive = end - 1),
                entry.id,
                titleFor(number),
                number.toDouble(),
            ).copy(
                read = original.read,
                lastPageRead = original.lastPageRead
                    .takeIf { it in (start - 1L)..(end - 2L) }
                    ?.minus(start - 1L) ?: 0L,
                sourceOrder = original.sourceOrder,
            )
        }
        val inserted = chapters.addAll(parts)
        check(inserted.size == parts.size)
        chapters.update(ChapterUpdate(id = original.id, memo = original.asSplitOriginal()))
        inserted.first().id
    }

    suspend fun extract(chapterId: Long, title: String, chapterTitle: String): Long = database.await(inTransaction = true) {
        require(title.isNotBlank())
        val original = checkNotNull(chapters.getChapterById(chapterId))
        val entry = manga.getMangaById(original.mangaId)
        val origin = original.slice
            ?: ChapterSlice(entry.source, entry.url, entry.ogTitle, original.url, original.name, original.scanlator)
        val newEntry = manga.insertNetworkManga(
            listOf(
                entry.copy(
                    id = -1,
                    url = "nessu-extracted:${UUID.randomUUID()}",
                    ogTitle = title,
                    favorite = true,
                    initialized = true,
                    dateAdded = System.currentTimeMillis(),
                    updateStrategy = UpdateStrategy.ONLY_FETCH_ONCE,
                    version = 1,
                    memo = JsonObject(emptyMap()),
                ),
            ),
        ).single()
        check(chapters.addAll(listOf(newChapter(original, origin, newEntry.id, chapterTitle, 1.0))).size == 1)
        newEntry.id
    }

    suspend fun restore(chapterId: Long): Long = database.await(inTransaction = true) {
        val part = checkNotNull(chapters.getChapterById(chapterId))
        val origin = checkNotNull(part.slice)
        val entry = manga.getMangaById(part.mangaId)
        check(entry.source == origin.sourceId && entry.url == origin.mangaUrl)
        val original = checkNotNull(chapters.getChapterByUrlAndMangaId(origin.url, entry.id))
        check(original.isSplitOriginal)
        val parts = chapters.getChapterByMangaId(entry.id).filter {
            it.slice?.let { slice -> slice.mangaUrl == origin.mangaUrl && slice.url == origin.url } == true
        }
        val ids = parts.map { it.id }
        chapters.removeChaptersWithIds(ids)
        check(chapters.getChapterByMangaId(entry.id).none { it.id in ids })
        chapters.update(
            ChapterUpdate(
                id = original.id,
                read = original.read || parts.all { it.read },
                lastPageRead = maxOf(
                    original.lastPageRead,
                    parts.filter { it.read || it.lastPageRead > 0 }
                        .maxOfOrNull { checkNotNull(it.slice).start + it.lastPageRead } ?: 0L,
                ),
                memo = original.clearSplitOriginal(),
            ),
        )
        original.id
    }

    private fun newChapter(original: Chapter, slice: ChapterSlice, mangaId: Long, name: String, number: Double): Chapter {
        val chapter = Chapter.create().copy(
            mangaId = mangaId,
            url = "nessu-slice:${UUID.randomUUID()}",
            name = name,
            scanlator = original.scanlator,
            chapterNumber = number,
            dateUpload = original.dateUpload,
            dateFetch = original.dateFetch,
            memo = slice.memo(),
        )
        return chapter.copy(memo = chapter.withCustomMetadata(null, number, null))
    }
}
// KMK <--
