package app.n_zik.android.feature.player.components.lyrics.fetching

import android.content.Context
import androidx.media3.common.MediaMetadata
import app.n_zik.android.betterlyrics.BetterLyrics
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler

import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.LyricsTable
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics
import app.n_zik.kugou.KuGou
import app.n_zik.lrclib.LrcLib

internal class LyricsWorkerTestFixture {
    private val context = mockk<Context>(relaxed = true)
    private val metadata = MediaMetadata.Builder()
        .setTitle("Test Title")
        .setArtist("Test Artist")
        .build()

    val lyricsDao = mockk<LyricsTable>()
    private val albumDao = mockk<AlbumTable>()
    val upserts = mutableListOf<Lyrics>()

    val lyricsUpdates = mutableListOf<Lyrics?>()
    val errorUpdates = mutableListOf<Boolean>()
    val checkedLrc = mutableListOf<Boolean>()
    val checkedKugou = mutableListOf<Boolean>()
    val checkedInnertube = mutableListOf<Boolean>()
    val fetchingStates = mutableListOf<Boolean>()

    // The injected providers let tests control Result values without MockK suspension ABI issues.
    var lrcLibResponse: suspend () -> Result<LrcLib.LyricsVariants>? =
        { Result.success(LrcLib.LyricsVariants(null, null)) }
    val providerCalls = mutableListOf<LyricsProvider>()
    var kuGouLyricsResult: Result<KuGou.Lyrics?>? = Result.success(null)
    var innertubeLyricsResult: Result<String?>? = Result.success(null)

    var lrcLibSearchCalls = 0
    var kuGouLyricsCalls = 0
    var innertubeLyricsCalls = 0
    fun setupMocks() {
        mockkObject(Database)
        every { Database.lyricsTable } returns lyricsDao
        every { Database.albumTable } returns albumDao

        coEvery { Database.transaction(any()) } coAnswers {
            firstArg<suspend Database.() -> Unit>().invoke(Database)
        }
        every { lyricsDao.findAllBySongId(any()) } returns flowOf(emptyList())
        every { lyricsDao.findBySongIdAndType(any(), any()) } returns flowOf(null)
        coEvery { lyricsDao.upsert(any()) } coAnswers {
            upserts += firstArg<Lyrics>()
            1L
        }
        every { albumDao.findBySongId(any()) } returns flowOf(null)

        mockkObject(BetterLyrics)
        coEvery { BetterLyrics.fetchTTML(any(), any(), any(), any()) } returns null

        lrcLibResponse = { Result.success(LrcLib.LyricsVariants(null, null)) }
        providerCalls.clear()
        kuGouLyricsResult = Result.success(null)
        innertubeLyricsResult = Result.success(null)
        lrcLibSearchCalls = 0
        kuGouLyricsCalls = 0
        innertubeLyricsCalls = 0
    }

    var timedLyrics: suspend (String) -> String? = { error("Unexpected YouTube Music lookup") }

    fun worker(
        scheduler: TestCoroutineScheduler,
        mediaDispatcher: CoroutineDispatcher = StandardTestDispatcher(scheduler)
    ) = LyricsFetchWorker(
        dataDispatcher = StandardTestDispatcher(scheduler),
        mediaDispatcher = mediaDispatcher,
        uiDispatcher = StandardTestDispatcher(scheduler),
        searchLrcLib = { _, _, _, _ ->
            providerCalls += LyricsProvider.LrcLib
            lrcLibSearchCalls++
            lrcLibResponse()
        },
        kuGouLyrics = { _, _, _ ->
            providerCalls += LyricsProvider.KuGou
            kuGouLyricsCalls++
            kuGouLyricsResult
        },
        innertubeLyrics = { _ -> innertubeLyricsCalls++; innertubeLyricsResult },
        youtubeMusicLyrics = timedLyrics,
    )

    suspend fun fetch(
        worker: LyricsFetchWorker,
        lyricsType: LyricsType,
        enabledProviders: Set<LyricsProvider> = LyricsProvider.entries.toSet(),
        forceAutoRetry: Boolean = false,
        mediaId: String = "song1",
        title: String? = "Test Title",
        durationProvider: () -> Long = { 213_000L }
    ) {
        worker.fetch(
            context = context,
            mediaId = mediaId,
            lyricsType = lyricsType,
            artistName = "Test Artist",
            title = title,
            mediaMetadata = metadata,
            durationProvider = durationProvider,
            playerEnableLyricsPopupMessage = false,
            onLyricsUpdated = { lyricsUpdates += it },
            onErrorUpdated = { errorUpdates += it },
            onCheckedLrcUpdated = { checkedLrc += it },
            onCheckedKugouUpdated = { checkedKugou += it },
            onCheckedInnertubeUpdated = { checkedInnertube += it },
            onFetchingStateChanged = { fetchingStates += it },
            enabledProviders = enabledProviders,
            forceAutoRetry = forceAutoRetry,
        )
    }

}
