package eu.kanade.tachiyomi.ui.reader.viewer

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

// KMK -->
class ReaderPageUpscalerTest {
    @Test
    fun `higher resolution mode overrides the small image threshold within the memory limit`() {
        canUpscaleReaderPage(1200, 1600, 1080, ReaderUpscaleMode.Small) shouldBe false
        canUpscaleReaderPage(1200, 1600, 1080, ReaderUpscaleMode.All) shouldBe true
        canUpscaleReaderPage(2000, 2000, 1080, ReaderUpscaleMode.All) shouldBe false
        canUpscaleReaderPage(400, 600, 1080, ReaderUpscaleMode.Off) shouldBe false
    }

    @Test
    fun `single pixel fills the doubled image`() {
        scaleReaderPixels2x(intArrayOf(7), 1, 1) {}.toList() shouldBe listOf(7, 7, 7, 7)
    }

    @Test
    fun `matching neighbors extend a single corner without replacing the center`() {
        val pixels = intArrayOf(
            0, 1, 0,
            1, 0, 0,
            0, 0, 0,
        )
        val result = scaleReaderPixels2x(pixels, 3, 3) {}
        listOf(result[14], result[15], result[20], result[21]) shouldBe listOf(1, 0, 0, 0)
    }
}
// KMK <--
