package eu.kanade.tachiyomi.ui.manga

import android.graphics.BitmapFactory
import android.os.SystemClock
import cafe.adriel.voyager.core.model.StateScreenModel
import com.aallam.similarity.NormalizedLevenshtein
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.util.ioCoroutineScope
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.util.QuerySanitizer.sanitize
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.text.Normalizer

// KMK -->
/** Shared by search and comparison so reopening this screen cannot bypass a source's cooldown. */
private object BetterSourceRequests {
    private val lock = Mutex()
    private val cooldowns = mutableMapOf<Long, Long>()
    private var nextRequestAt = 0L

    suspend fun <T> call(source: HttpSource, request: suspend () -> T): T? = lock.withLock {
        val now = SystemClock.elapsedRealtime()
        cooldowns.entries.removeAll { it.value <= now }
        if (source.id in cooldowns) return@withLock null
        delay((nextRequestAt - now).coerceAtLeast(0L))
        try {
            withTimeoutOrNull(12_000L) { request() }
        } catch (error: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        } catch (error: Exception) {
            if (error is HttpException && error.code in setOf(403, 429, 503)) {
                cooldowns[source.id] = SystemClock.elapsedRealtime() + 60_000
            }
            logcat { "Source comparison request failed for ${source.id}: ${error.javaClass.simpleName}" }
            null
        } catch (error: NotImplementedError) {
            logcat { "Unsupported comparison operation in source ${source.id}" }
            null
        } catch (error: LinkageError) {
            logcat { "Incompatible source during comparison: ${source.id}" }
            null
        } finally {
            nextRequestAt = SystemClock.elapsedRealtime() + 450
        }
    }
}

internal class BetterSourceScreenModel(
    mangaId: Long,
    private val getManga: GetManga = Injekt.get(),
    private val extensionManager: ExtensionManager = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val sourcePreferences: SourcePreferences = Injekt.get(),
    private val networkToLocalManga: NetworkToLocalManga = Injekt.get(),
) : StateScreenModel<BetterSourceScreenModel.State>(State()) {
    data class Candidate(val manga: Manga, val source: HttpSource, val titleScore: Double) {
        val key: Pair<Long, String> get() = source.id to manga.url
    }

    data class Comparison(
        val originalLatest: String?,
        val candidateLatest: String?,
        val originalCount: Int?,
        val candidateCount: Int?,
        val commonChapter: Double?,
        val originalWidths: List<Int>,
        val candidateWidths: List<Int>,
    )

    data class State(
        val original: Manga? = null,
        val loadingSources: Boolean = true,
        val sources: List<HttpSource> = emptyList(),
        val pinnedIds: Set<Long> = emptySet(),
        val selectedIds: Set<Long> = emptySet(),
        val searching: Boolean = false,
        val hasSearched: Boolean = false,
        val scanned: Int = 0,
        val total: Int = 0,
        val unavailable: Int = 0,
        val candidates: List<Candidate> = emptyList(),
        val comparing: Pair<Long, String>? = null,
        val comparisons: Map<Pair<Long, String>, Comparison> = emptyMap(),
        val opening: Boolean = false,
        val target: Manga? = null,
        val targetFailed: Boolean = false,
    )

    private data class NumberedChapter(val number: Double, val chapter: SChapter)

    private val similarity = NormalizedLevenshtein()
    private var originalChapters: List<SChapter>? = null
    private val originalPages = mutableMapOf<String, List<Page>>()
    private val originalWidths = mutableMapOf<Pair<String, Int>, Int>()

    private var searchJob: Job? = null

    init {
        ioCoroutineScope.launch {
            try {
                val original = getManga.await(mangaId) ?: return@launch
                val hidden = sourcePreferences.hiddenExtensionPackages.get()
                val installed = extensionManager.installedExtensionsSnapshot()
                    .filterNot { it.pkgName in hidden }
                    .flatMap { extension -> extension.sources.map { it.id } }
                    .toSet()
                val pinned = sourcePreferences.pinnedSources.get().mapNotNullTo(mutableSetOf()) { it.toLongOrNull() }
                val originalLanguage = sourceManager.get(original.source)?.lang
                val sources = sourceManager.getVisibleOnlineSources()
                    .filter { it.id in installed && it.id != original.source }
                    .sortedWith(
                        compareByDescending<HttpSource> { it.id in pinned }
                            .thenByDescending { it.lang == originalLanguage }
                            .thenBy { it.name },
                    )
                val eligibleIds = sources.mapTo(mutableSetOf()) { it.id }
                val pinnedIds = eligibleIds.intersect(pinned)
                mutableState.update {
                    it.copy(
                        original = original,
                        sources = sources,
                        pinnedIds = pinnedIds,
                        selectedIds = pinnedIds.ifEmpty { eligibleIds },
                    )
                }
            } finally {
                mutableState.update { it.copy(loadingSources = false) }
            }
        }
    }

    fun selectSources(ids: Set<Long>) {
        mutableState.update { current ->
            if (current.searching || current.comparing != null || current.opening || current.target != null) {
                current
            } else {
                val selected = current.sources.map { it.id }.filterTo(mutableSetOf()) { it in ids }
                // Keep the displayed results tied to the selected set.
                if (selected == current.selectedIds) {
                    current
                } else {
                    current.copy(
                        selectedIds = selected,
                        hasSearched = false,
                        scanned = 0,
                        total = 0,
                        unavailable = 0,
                        candidates = emptyList(),
                        comparisons = emptyMap(),
                        targetFailed = false,
                    )
                }
            }
        }
    }

    fun startSearch() {
        val current = state.value
        val original = current.original ?: return
        if (current.searching || current.comparing != null || current.opening || current.target != null) return
        val sources = current.sources.filter { it.id in current.selectedIds }
        if (sources.isEmpty()) return
        mutableState.update {
            it.copy(
                searching = true,
                hasSearched = true,
                scanned = 0,
                total = sources.size,
                unavailable = 0,
                candidates = emptyList(),
                comparisons = emptyMap(),
                targetFailed = false,
            )
        }
        searchJob = ioCoroutineScope.launch { search(original, sources) }
    }

    private suspend fun search(original: Manga, sources: List<HttpSource>) {
        try {
            val title = normalizedTitle(original.title)
            val query = original.title.sanitize()
            if (query.isBlank()) return
            for (source in sources) {
                val result = BetterSourceRequests.call(source) {
                    source.getSearchManga(1, query, source.getFilterList())
                }
                val candidates = result?.mangas.orEmpty()
                    .distinctBy { it.url }
                    .map { entry ->
                        val score = if (title.isEmpty()) 0.0 else similarity.similarity(title, normalizedTitle(entry.title))
                        Candidate(entry.toDomainManga(source.id), source, score)
                    }
                    .filter { it.titleScore >= 0.45 }
                    .sortedByDescending { it.titleScore }
                    .take(2)
                mutableState.update {
                    it.copy(
                        scanned = it.scanned + 1,
                        unavailable = it.unavailable + if (result == null) 1 else 0,
                        candidates = (it.candidates + candidates).sortedByDescending(Candidate::titleScore),
                    )
                }
            }
        } finally {
            mutableState.update { it.copy(searching = false) }
        }
    }

    fun compare(candidate: Candidate) {
        val original = state.value.original ?: return
        if (state.value.comparing != null || candidate.key in state.value.comparisons) return
        mutableState.update { it.copy(comparing = candidate.key) }
        ioCoroutineScope.launch {
            try {
                val source = sourceManager.get(original.source) as? HttpSource
                val origin = originalChapters ?: source?.let { fetchChapters(it, original) }?.also { originalChapters = it }
                val alternative = fetchChapters(candidate.source, candidate.manga)
                val originNumbered = origin.orEmpty().numbered(original.title)
                val alternativeNumbered = alternative.orEmpty().numbered(candidate.manga.title)
                val originalByNumber = originNumbered.groupBy(NumberedChapter::number)
                val alternativeByNumber = alternativeNumbered.groupBy(NumberedChapter::number)
                val common = originalByNumber.keys.intersect(alternativeByNumber.keys)
                    .filter { originalByNumber.getValue(it).size == 1 && alternativeByNumber.getValue(it).size == 1 }
                    .maxOrNull()
                var originWidths = emptyList<Int>()
                var candidateWidths = emptyList<Int>()
                if (source != null && common != null) {
                    val originChapter = originalByNumber.getValue(common).single().chapter
                    val candidateChapter = alternativeByNumber.getValue(common).single().chapter
                    val originalList = originalPages[originChapter.url] ?: fetchPages(source, originChapter)
                        ?.also { originalPages[originChapter.url] = it }
                    val alternativeList = fetchPages(candidate.source, candidateChapter)
                    if (!originalList.isNullOrEmpty() && !alternativeList.isNullOrEmpty()) {
                        // A different page count can mean a different edit, or a strip split at different boundaries.
                        val indices = if (originalList.size == alternativeList.size) {
                            listOf(0, originalList.size / 2).distinct()
                        } else {
                            emptyList()
                        }
                        val pairs = indices.mapNotNull { index ->
                            val key = originChapter.url to index
                            val first = originalWidths[key] ?: measureWidth(source, originalList[index])
                                ?.also { originalWidths[key] = it }
                            val second = if (first != null) measureWidth(candidate.source, alternativeList[index]) else null
                            if (first != null && second != null) first to second else null
                        }
                        originWidths = pairs.map { it.first }
                        candidateWidths = pairs.map { it.second }
                    }
                }
                val comparison = Comparison(
                    originNumbered.maxByOrNull { it.number }?.chapter?.name ?: origin?.firstOrNull()?.name,
                    alternativeNumbered.maxByOrNull { it.number }?.chapter?.name ?: alternative?.firstOrNull()?.name,
                    origin?.size,
                    alternative?.size,
                    common,
                    originWidths,
                    candidateWidths,
                )
                mutableState.update { it.copy(comparisons = it.comparisons + (candidate.key to comparison)) }
            } finally {
                mutableState.update { it.copy(comparing = null) }
            }
        }
    }

    fun prepareMigration(candidate: Candidate) {
        if (state.value.opening || state.value.target != null || state.value.comparing != null) return
        searchJob?.cancel()
        mutableState.update { it.copy(opening = true, targetFailed = false) }
        ioCoroutineScope.launch {
            try {
                val target = networkToLocalManga(candidate.manga, updateInfo = false)
                mutableState.update { it.copy(target = target) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                mutableState.update { it.copy(targetFailed = true) }
            } finally {
                mutableState.update { it.copy(opening = false) }
            }
        }
    }

    fun dismissMigration() {
        mutableState.update { it.copy(target = null) }
    }

    private suspend fun fetchChapters(source: HttpSource, manga: Manga): List<SChapter>? =
        BetterSourceRequests.call(source) {
            source.getMangaUpdate(manga.toSManga(), emptyList(), fetchDetails = false, fetchChapters = true).chapters
        }

    private suspend fun fetchPages(source: HttpSource, chapter: SChapter) =
        BetterSourceRequests.call(source) { source.getPageList(chapter) }

    private suspend fun measureWidth(source: HttpSource, page: Page): Int? {
        if (page.imageUrl.isNullOrBlank()) {
            page.imageUrl = BetterSourceRequests.call(source) { source.getImageUrl(page) } ?: return null
        }
        return BetterSourceRequests.call(source) {
            source.getImage(page).use { response ->
                val input = response.body.source()
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                for (limit in listOf(16_384L, 65_536L, 262_144L)) {
                    val available = input.request(limit)
                    val count = minOf(limit, input.buffer.size).toInt()
                    val header = input.buffer.snapshot(count).toByteArray()
                    BitmapFactory.decodeByteArray(header, 0, count, options)
                    if (options.outWidth > 0) return@use options.outWidth
                    if (!available) break
                }
                null
            }
        }
    }

    private fun List<SChapter>.numbered(title: String) = mapNotNull { chapter ->
        val number = ChapterRecognition.parseChapterNumber(title, chapter.name, chapter.chapter_number.toDouble())
        if (number.isFinite() && number >= 0.0) NumberedChapter(number, chapter) else null
    }

    private fun normalizedTitle(title: String): String =
        Normalizer.normalize(title.lowercase(), Normalizer.Form.NFKD)
            .replace(Regex("""\p{M}+"""), "")
            .filter(Char::isLetterOrDigit)
}
// KMK <--
