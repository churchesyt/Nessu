package tachiyomi.domain.chapter.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

// KMK -->
@Serializable
data class ChapterSlice(
    val sourceId: Long,
    val mangaUrl: String,
    val mangaTitle: String,
    val url: String,
    val name: String,
    val scanlator: String?,
    val start: Int = 0,
    val endExclusive: Int? = null,
) {
    fun <T> pages(pages: List<T>): List<T> {
        val end = endExclusive ?: pages.size
        require(start in pages.indices && end in start + 1..pages.size)
        return pages.subList(start, end)
    }

    fun memo(): JsonObject = JsonObject(mapOf(KEY to Json.encodeToJsonElement(this)))

    companion object {
        internal const val KEY = "nessuChapterSlice"
    }
}

val Chapter.slice: ChapterSlice?
    get() = memo[ChapterSlice.KEY]?.let { runCatching { Json.decodeFromJsonElement<ChapterSlice>(it) }.getOrNull() }

val Chapter.isSplitOriginal: Boolean
    get() = (memo["nessuSplitOriginal"] as? JsonPrimitive)?.booleanOrNull == true

fun Chapter.asSplitOriginal(): JsonObject = JsonObject(memo + ("nessuSplitOriginal" to JsonPrimitive(true)))
fun Chapter.clearSplitOriginal(): JsonObject = JsonObject(memo - "nessuSplitOriginal")
// KMK <--
