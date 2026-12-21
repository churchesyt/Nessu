package tachiyomi.domain.chapter.interactor

import exh.source.MERGED_SOURCE_ID
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.MergedMangaReference

// KMK -->
class MergedChapterVisibilityTest {
    @Test
    fun `manual selection mixes entries even when automatic selection prefers one source`() {
        val merge = MergedMangaReference(
            id = 1L,
            isInfoManga = false,
            getChapterUpdates = false,
            chapterSortMode = MergedMangaReference.CHAPTER_SORT_MOST_CHAPTERS,
            chapterPriority = -1,
            downloadChapters = false,
            mergeId = 1L,
            mergeUrl = "merged-entry",
            mangaId = 1L,
            mangaUrl = "merged-entry",
            mangaSourceId = MERGED_SOURCE_ID,
        )
        val selection = setOf(11L, 22L, 13L)
        val chapters = (1L..2L).flatMap { source ->
            (1L..3L).map { number ->
                val chapter = Chapter.create().copy(
                    id = source * 10 + number,
                    mangaId = source + 1,
                    chapterNumber = number.toDouble(),
                )
                chapter.copy(memo = chapter.withVisibility(chapter.id in selection, merge.mergeUrl))
            }
        }
        deduplicateMergedChapters(listOf(merge), chapters).map { it.id } shouldBe listOf(13L, 22L, 11L)
        chapters.all { it.visibilityOverride() == null } shouldBe true
    }
}
// KMK <--
