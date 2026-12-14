package tachiyomi.domain.chapter.interactor

import exh.source.MERGED_SOURCE_ID
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.MergedMangaReference

// KMK -->
class MergedUnreadCountTest {
    @Test
    fun `counts only the chapters shown for the configured merge mode`() {
        val firstSource = (1..10).map { number -> chapter(1, number, read = number == 1) }
        val secondSource = (1..20).map { number -> chapter(2, number, read = false) }
        val chapters = firstSource + secondSource
        val priority = configuration(MergedMangaReference.CHAPTER_SORT_PRIORITY)
        val mostChapters = configuration(MergedMangaReference.CHAPTER_SORT_MOST_CHAPTERS)
        val noDeduplication = configuration(MergedMangaReference.CHAPTER_SORT_NONE)

        deduplicateMergedChapters(priority, chapters).count { !it.read } shouldBe 19
        deduplicateMergedChapters(mostChapters, chapters).count { !it.read } shouldBe 20
        deduplicateMergedChapters(noDeduplication, chapters).count { !it.read } shouldBe 29
    }

    private fun chapter(mangaId: Long, number: Int, read: Boolean) = Chapter.create().copy(
        id = mangaId * 100 + number,
        mangaId = mangaId,
        chapterNumber = number.toDouble(),
        read = read,
    )

    private fun configuration(sortMode: Int) = listOf(
        reference(0, MERGED_SOURCE_ID, sortMode),
        reference(1, 10, sortMode),
        reference(2, 20, sortMode),
    )

    private fun reference(mangaId: Long, sourceId: Long, sortMode: Int) = MergedMangaReference(
        id = mangaId,
        isInfoManga = false,
        getChapterUpdates = true,
        chapterSortMode = sortMode,
        chapterPriority = mangaId.toInt(),
        downloadChapters = false,
        mergeId = 0,
        mergeUrl = "",
        mangaId = mangaId,
        mangaUrl = "",
        mangaSourceId = sourceId,
    )
}
// KMK <--
