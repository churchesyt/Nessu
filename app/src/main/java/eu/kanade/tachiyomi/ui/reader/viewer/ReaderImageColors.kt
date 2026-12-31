package eu.kanade.tachiyomi.ui.reader.viewer

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter

// KMK -->
internal fun readerImageColorFilter(
    grayscale: Boolean,
    inverted: Boolean,
    saturation: Int,
    contrast: Int,
    brightness: Int,
    temperature: Int,
): ColorMatrixColorFilter? {
    if (!grayscale && !inverted && saturation == 100 && contrast == 100 && brightness == 0 && temperature == 0) return null
    val matrix = ColorMatrix().apply {
        setSaturation(if (grayscale) 0f else saturation / 100f)
        if (contrast != 100 || brightness != 0 || temperature != 0) {
            val scale = contrast / 100f
            val offset = 127.5f * (1f - scale) + brightness * 2.55f
            val warmth = if (grayscale) 0f else temperature * 0.9f
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        scale, 0f, 0f, 0f, offset + warmth,
                        0f, scale, 0f, 0f, offset,
                        0f, 0f, scale, 0f, offset - warmth,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }
        if (inverted) {
            postConcat(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f,
                    ),
                ),
            )
        }
    }
    return ColorMatrixColorFilter(matrix)
}
// KMK <--
