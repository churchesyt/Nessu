package eu.kanade.domain.track.interactor

import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.track.Tracker
import exh.source.MERGED_SOURCE_ID
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetMergedChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.interactor.InsertTrack
import tachiyomi.domain.track.model.Track

// KMK -->
class MergedTrackProgressTest {
    private val manga = mockk<Manga> {
        every { id } returns 42L
        every { source } returns MERGED_SOURCE_ID
    }
    private val getManga = mockk<GetManga> {
        coEvery { await(42L) } returns manga
    }
    private val preferences = mockk<TrackPreferences> {
        every { isTrackProgressPaused(manga) } returns false
    }
    private val getMergedChapters = mockk<GetMergedChaptersByMangaId>()
    private val updateChapter = mockk<UpdateChapter>(relaxUnitFun = true)
    private val insertTrack = mockk<InsertTrack>(relaxUnitFun = true)
    private val tracker = mockk<Tracker> {
        coEvery { update(any(), any()) } returns mockk()
        every { hasNotStartedReading(any()) } returns false
    }
    private val sync = SyncChapterProgressWithTrack(updateChapter, insertTrack, mockk(), getManga, preferences, getMergedChapters)
    private val track = Track(
        id = 1,
        mangaId = 42,
        trackerId = 2,
        remoteId = 3,
        libraryId = null,
        title = "Series",
        lastChapterRead = 0.0,
        totalChapters = 10,
        status = 1,
        score = 0.0,
        remoteUrl = "",
        startDate = 0,
        finishDate = 0,
        private = false,
    )

    @Test
    fun `sync sends episode nine after reading one through seven, eight and nine`() = runBlocking {
        coEvery { getMergedChapters.await(42L) } returns listOf(
            chapter(id = 10, number = 10.0, read = false),
            chapter(id = 9, number = 9.0),
            chapter(id = 8, number = 8.0),
            chapter(id = 1, number = 1.0, end = 7.0),
        )

        sync.sync(42L, track, tracker)

        coVerify { tracker.update(match { it.last_chapter_read == 9.0 }, any()) }
        coVerify { insertTrack.await(track.copy(lastChapterRead = 9.0)) }
    }

    @Test
    fun `remote progress only marks a range read once it reaches the end`() = runBlocking {
        coEvery { getMergedChapters.await(42L) } returns listOf(chapter(id = 1, number = 1.0, end = 7.0, read = false))

        sync.sync(42L, track.copy(lastChapterRead = 6.0), tracker)
        coVerify(exactly = 0) { updateChapter.awaitAll(any()) }

        sync.sync(42L, track.copy(lastChapterRead = 7.0), tracker)
        coVerify(exactly = 1) { updateChapter.awaitAll(match { it.single().id == 1L && it.single().read == true }) }
    }

    private fun chapter(id: Long, number: Double, end: Double? = null, read: Boolean = true): Chapter {
        val chapter = Chapter.create().copy(id = id, chapterNumber = 1.0, read = read)
        return chapter.copy(memo = chapter.withCustomMetadata(null, number, end))
    }
}
// KMK <--
