package eu.kanade.domain.track.interactor

import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.Tracker
import exh.source.MERGED_SOURCE_ID
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.GetMergedChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.isSplitOriginal
import tachiyomi.domain.chapter.model.slice
import tachiyomi.domain.chapter.model.toChapterUpdate
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.interactor.InsertTrack
import tachiyomi.domain.track.model.Track
import kotlin.math.max

class SyncChapterProgressWithTrack(
    private val updateChapter: UpdateChapter,
    private val insertTrack: InsertTrack,
    private val getChaptersByMangaId: GetChaptersByMangaId,
    // KMK -->
    private val getManga: GetManga,
    private val trackPreferences: TrackPreferences,
    private val getMergedChaptersByMangaId: GetMergedChaptersByMangaId,
    // KMK <--
) {
    /**
     * Sync chapter progress with the [EnhancedTracker]
     */
    suspend fun await(
        mangaId: Long,
        remoteTrack: Track,
        tracker: Tracker,
    ): Int? {
        if (tracker !is EnhancedTracker) {
            return null
        }
        // KMK -->
        return sync(mangaId, remoteTrack, tracker)
    }

    /**
     * Sync chapter progress with the all trackers.
     */
    suspend fun sync(
        mangaId: Long,
        remoteTrack: Track,
        tracker: Tracker,
    ): Int? {
        val manga = getManga.await(mangaId) ?: return null
        if (trackPreferences.isTrackProgressPaused(manga)) return null
        val merged = manga.source == MERGED_SOURCE_ID
        val chapters = getTrackingChapters(manga)
            .filter { it.trackingNumber(merged) >= 0 }
        // KMK <--
        // Current chapters in database, sort by source's order because database's order is a mess
        val dbChapters = chapters
            // KMK -->
            .sortedByDescending { it.sourceOrder }
        // KMK <--

        val hasSlices = chapters.any { it.slice != null }
        val sortedChapters = dbChapters.sortedBy { if (merged || hasSlices) it.readingNumber else it.chapterNumber }

        // KMK -->
        var lastCheckChapter: Double
        var checkingChapter = 0.0

        /**
         * Chapters to update to follow tracker: only continuous incremental chapters
         * any abnormal chapter number will stop it from updating read status further.
         * Some mangas has name such as Volume 2 Chapter 1 which will corrupt the order
         * if we sort by chapterNumber.
         */
        val chaptersCoveredByTracker = if (merged || hasSlices) {
            sortedChapters.filter { it.trackingNumber(merged) <= remoteTrack.lastChapterRead }
        } else {
            dbChapters.takeWhile { chapter ->
                lastCheckChapter = checkingChapter
                checkingChapter = chapter.chapterNumber
                chapter.chapterNumber >= lastCheckChapter && chapter.chapterNumber <= remoteTrack.lastChapterRead
            }
        }
        val chapterUpdates = chaptersCoveredByTracker
            .filter { chapter -> !chapter.read }
            // KMK <--
            .map { it.copy(read = true).toChapterUpdate() }

        // only take into account continuous reading
        val localLastRead = sortedChapters.takeWhile { it.read }.maxOfOrNull { it.trackingNumber(merged) } ?: 0.0
        // Tracker will update to latest read chapter
        val lastRead = max(remoteTrack.lastChapterRead, localLastRead)
        val updatedTrack = remoteTrack.copy(lastChapterRead = lastRead)

        try {
            // Update Tracker to localLastRead if needed
            if (lastRead > remoteTrack.lastChapterRead) {
                tracker.update(updatedTrack.toDbTrack())
                // update Track in database
                insertTrack.await(updatedTrack)
            }
            // KMK -->
            // Always update local chapters following Tracker even past chapters
            if (chapterUpdates.isNotEmpty() &&
                !tracker.hasNotStartedReading(remoteTrack.status)
            ) {
                updateChapter.awaitAll(chapterUpdates)
                return lastRead.toInt()
            }
            // KMK <--
        } catch (e: Throwable) {
            logcat(LogPriority.WARN, e)
        }
        // KMK -->
        return null
        // KMK <--
    }

    // KMK -->
    internal suspend fun getTrackingChapters(manga: Manga): List<Chapter> =
        if (manga.source == MERGED_SOURCE_ID) {
            getMergedChaptersByMangaId.await(manga.id)
        } else {
            getChaptersByMangaId.await(manga.id).filterNot { it.isSplitOriginal }
        }
    // KMK <--
}

// KMK -->
internal fun Chapter.trackingNumber(merged: Boolean): Double = if (merged || slice != null) readingNumberEnd else chapterNumber
// KMK <--
