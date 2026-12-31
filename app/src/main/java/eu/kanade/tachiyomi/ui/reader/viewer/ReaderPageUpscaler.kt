package eu.kanade.tachiyomi.ui.reader.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import okio.BufferedSource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.IOException
import kotlin.coroutines.coroutineContext

// KMK -->
private val upscaleDispatcher = Dispatchers.Default.limitedParallelism(1)

internal enum class ReaderUpscaleMode { Off, Small, All }

internal fun readerUpscaleModes() = with(Injekt.get<ReaderPreferences>()) {
    combine(upscaleSmallPages.changes(), upscaleLargePages.changes()) { enabled, includeLarge ->
        readerUpscaleMode(enabled, includeLarge)
    }.distinctUntilChanged()
}

internal fun readerUpscaleMode(enabled: Boolean, includeLarge: Boolean): ReaderUpscaleMode = when {
    !enabled -> ReaderUpscaleMode.Off
    includeLarge -> ReaderUpscaleMode.All
    else -> ReaderUpscaleMode.Small
}

internal suspend fun upscaleReaderPage(
    context: Context,
    source: BufferedSource,
    animated: Boolean,
    mode: ReaderUpscaleMode,
): Bitmap? {
    if (animated || mode == ReaderUpscaleMode.Off) return null
    return withContext(upscaleDispatcher) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            source.peek().inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (!canUpscaleReaderPage(width, height, context.resources.displayMetrics.widthPixels, mode)) {
                return@withContext null
            }
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val bitmap = source.peek().inputStream().use { BitmapFactory.decodeStream(it, null, options) }
                ?: return@withContext null
            val scaledPixels = try {
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                val coroutine = coroutineContext
                scaleReaderPixels2x(pixels, width, height) { coroutine.ensureActive() }
            } finally {
                bitmap.recycle()
            }
            Bitmap.createBitmap(scaledPixels, width * 2, height * 2, Bitmap.Config.ARGB_8888)
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

internal fun canUpscaleReaderPage(width: Int, height: Int, screenWidth: Int, mode: ReaderUpscaleMode): Boolean {
    return when (mode) {
        ReaderUpscaleMode.Off -> false
        ReaderUpscaleMode.Small ->
            width in 1..720 && height in 1..1536 &&
                width * height <= 500_000 && width < screenWidth
        ReaderUpscaleMode.All -> width in 1..2048 && height in 1..2048 && width * height <= 2_000_000
    }
}

/** Applies the pixel rules documented at https://www.scale2x.it/algorithm. */
internal fun scaleReaderPixels2x(pixels: IntArray, width: Int, height: Int, checkActive: () -> Unit): IntArray {
    val stride = width * 2
    val output = IntArray(stride * height * 2)
    for (y in 0 until height) {
        checkActive()
        val row = y * width
        val above = maxOf(y - 1, 0) * width
        val below = minOf(y + 1, height - 1) * width
        for (x in 0 until width) {
            val center = pixels[row + x]
            val north = pixels[above + x]
            val south = pixels[below + x]
            val west = pixels[row + maxOf(x - 1, 0)]
            val east = pixels[row + minOf(x + 1, width - 1)]
            val edge = north != south && west != east
            val top = (y * stride + x) * 2
            output[top] = if (edge && west == north) west else center
            output[top + 1] = if (edge && north == east) east else center
            output[top + stride] = if (edge && west == south) west else center
            output[top + stride + 1] = if (edge && south == east) east else center
        }
    }
    return output
}
// KMK <--
