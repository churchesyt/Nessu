package eu.kanade.tachiyomi.ui.reader.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import tachiyomi.core.common.util.system.ImageUtil
import java.io.File
import java.io.InputStream
import kotlin.math.pow
import kotlin.math.roundToInt

// KMK -->
private val exportDispatcher = Dispatchers.Default.limitedParallelism(1)

internal suspend fun writeAdjustedReaderImage(
    context: Context,
    preferences: ReaderPreferences,
    openPage: () -> InputStream,
    destination: File,
): Unit = withContext(exportDispatcher) {
    val mode = readerUpscaleMode(preferences.upscaleSmallPages.get(), preferences.upscaleLargePages.get())
    var bitmap = openPage().source().buffer().use { source ->
        val animated = ImageUtil.isAnimatedAndSupported(source.peek())
        upscaleReaderPage(context, source, animated, mode) ?: run {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
                inMutable = true
            }
            source.peek().inputStream().use { BitmapFactory.decodeStream(it, null, options) }
            check(options.outWidth > 0 && options.outHeight > 0)
            var sample = 1
            while (options.outWidth.toLong() * options.outHeight / sample / sample > 8_000_000L) sample *= 2
            options.inSampleSize = sample
            options.inJustDecodeBounds = false
            checkNotNull(source.inputStream().use { BitmapFactory.decodeStream(it, null, options) })
        }
    }
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val gamma = preferences.imageGamma.get().coerceIn(50, 200)
            val sharpness = preferences.imageSharpness.get().coerceIn(0, 100)
            if (gamma != 100 || sharpness != 0) {
                if (!bitmap.isMutable) {
                    val mutable = checkNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, true))
                    bitmap.recycle()
                    bitmap = mutable
                }
                val coroutine = coroutineContext
                bitmap.applyDetails(gamma, sharpness) { coroutine.ensureActive() }
            }
        }
        val filter = readerImageColorFilter(
            preferences.grayscale.get(),
            preferences.invertedColors.get(),
            preferences.imageSaturation.get().coerceIn(0, 200),
            preferences.imageContrast.get().coerceIn(0, 200),
            preferences.imageBrightness.get().coerceIn(-50, 50),
            preferences.imageTemperature.get().coerceIn(-50, 50),
        )
        if (filter != null) {
            val colored = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            try {
                Canvas(colored).drawBitmap(bitmap, 0f, 0f, Paint().apply { colorFilter = filter })
            } catch (e: Throwable) {
                colored.recycle()
                throw e
            }
            bitmap.recycle()
            bitmap = colored
        }
        destination.outputStream().buffered().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally {
        bitmap.recycle()
    }
}

/** Match the reader shader at the exported pixel resolution, using three rows of source pixels. */
private fun Bitmap.applyDetails(gamma: Int, sharpness: Int, checkActive: () -> Unit) {
    var above = IntArray(width)
    var row = IntArray(width)
    var below = IntArray(width)
    val output = IntArray(width)
    val gammaTable = IntArray(256) { (255f * (it / 255f).pow(100f / gamma)).roundToInt() }
    val strength = sharpness / 200f
    getPixels(row, 0, width, 0, 0, width, 1)
    row.copyInto(above)
    getPixels(below, 0, width, 0, minOf(1, height - 1), width, 1)
    for (y in 0 until height) {
        checkActive()
        for (x in row.indices) {
            val center = row[x]
            if (strength == 0f) {
                output[x] = (center and 0xFF000000.toInt()) or
                    (gammaTable[center ushr 16 and 255] shl 16) or
                    (gammaTable[center ushr 8 and 255] shl 8) or gammaTable[center and 255]
            } else {
                val left = row[maxOf(x - 1, 0)]
                val right = row[minOf(x + 1, width - 1)]
                val north = above[x]
                val south = below[x]
                fun adjust(shift: Int): Int {
                    val value = center ushr shift and 255
                    val average = (
                        (left ushr shift and 255) + (right ushr shift and 255) +
                            (north ushr shift and 255) + (south ushr shift and 255)
                        ) * 0.25f
                    return gammaTable[(value + strength * (value - average)).roundToInt().coerceIn(0, 255)]
                }
                output[x] = (center and 0xFF000000.toInt()) or (adjust(16) shl 16) or (adjust(8) shl 8) or adjust(0)
            }
        }
        setPixels(output, 0, width, 0, y, width, 1)
        val reusable = above
        above = row
        row = below
        below = reusable
        if (y + 2 < height) {
            getPixels(below, 0, width, 0, y + 2, width, 1)
        } else {
            row.copyInto(below)
        }
    }
}
// KMK <--
