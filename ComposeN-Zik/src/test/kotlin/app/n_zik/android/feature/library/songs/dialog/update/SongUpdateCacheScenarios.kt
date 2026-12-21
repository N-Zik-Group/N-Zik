package app.n_zik.android.feature.library.songs.dialog.update

import androidx.media3.datasource.cache.Cache
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import app.n_zik.android.data.database.tables.FormatTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.playback.song

internal class SongUpdateCacheScenarios(
    private val songTable: SongTable,
    private val formatTable: FormatTable,
    private val cache: Cache,
    private val downloadCache: Cache,
    private val binder: PlayerServiceModern.Binder,
    private val entry: Song,
    private val storedRow: Song,
) {
    fun playbackCacheResetPreservesOfflineBytesAndSharedFormatMetadata() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow

        // JUnit invokes these synchronous tests, which wait for the suspend update to complete.
        runBlocking {
            runSongUpdate(binder, entry, SongUpdateSelection(cache = true))
        }

        verify(exactly = 1) { cache.removeResource("video_00001") }
        verify(exactly = 0) { downloadCache.removeResource(any()) }
        verify(exactly = 1) { WaveformExtractor.deleteWaveformOrThrow(any(), "video_00001") }
        coVerify(exactly = 0) { formatTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { formatTable.updateContentLengthOf(any()) }
        coVerify(exactly = 0) { formatTable.upsert(any()) }
    }

    fun cacheOperationsSkippedWhenUnticked() {
        coEvery { songTable.findByIdDirect("video_00001") } returns storedRow
        val item = SongUpdateProviderFixtures.songItem("Fetched title", listOf(SongUpdateProviderFixtures.author("Tanchiky", "UC_A")))

        // JUnit invokes these synchronous tests, which wait for the suspend update to complete.
        runBlocking {
            coEvery { Innertube.song("video_00001") } returns SongUpdateProviderFixtures.fetchResult(Result.success(item))
            runSongUpdate(binder, entry, SongUpdateSelection(title = true))
        }

        verify(exactly = 0) { SongUpdateCoverReset.reset(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { cache.removeResource(any()) }
        verify(exactly = 0) { downloadCache.removeResource(any()) }
        verify(exactly = 0) { WaveformExtractor.deleteWaveformOrThrow(any(), any()) }
        coVerify(exactly = 0) { formatTable.deleteBySongId(any()) }
        coVerify(exactly = 0) { formatTable.updateContentLengthOf(any()) }
    }
}
