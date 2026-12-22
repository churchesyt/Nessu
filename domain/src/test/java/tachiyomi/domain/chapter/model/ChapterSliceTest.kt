package tachiyomi.domain.chapter.model

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

// KMK -->
class ChapterSliceTest {
    private val origin = ChapterSlice(1, "/series", "Series", "/chapter", "Chapter", null)

    @Test
    fun `page windows partition the original without sharing boundary pages`() {
        val pages = (1..200).toList()
        val ranges = listOf(origin.copy(endExclusive = 32), origin.copy(start = 32, endExclusive = 60), origin.copy(start = 60))
        ranges.map { it.pages(pages).size } shouldBe listOf(32, 28, 140)
        ranges.flatMap { it.pages(pages) } shouldBe pages
    }

    @Test
    fun `chapter metadata retains the original source and exact page bounds`() {
        val slice = origin.copy(start = 32, endExclusive = 60)
        val chapter = Chapter.create().copy(memo = slice.memo())
        chapter.copy(memo = chapter.withCustomMetadata("Chapter 2", 2.0, null)).slice shouldBe slice
        assertThrows(IllegalArgumentException::class.java) { slice.pages((1..55).toList()) }
    }
}
// KMK <--
