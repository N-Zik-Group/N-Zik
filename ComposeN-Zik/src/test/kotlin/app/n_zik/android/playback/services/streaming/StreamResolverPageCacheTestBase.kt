package app.n_zik.android.playback.services.streaming

import java.util.concurrent.Executor
import kotlin.coroutines.SuspendFunction1

import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.slot
import io.mockk.unmockkAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before

import app.n_zik.android.playback.services.metadata.upsertSongInfoNetworkCheck
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.data.database.tables.SongAlbumMapTable
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.innertube.requests.search.guestSearchItems
import app.n_zik.innertube.requests.playback.nextPage
import app.n_zik.innertube.requests.search.searchPage

internal abstract class StreamResolverPageCacheTestBase {
    protected val songArtistMapTable = mockk<SongArtistMapTable>(relaxed = true)
    protected val songAlbumMapTable = mockk<SongAlbumMapTable>(relaxed = true)
    protected val artistTable = mockk<ArtistTable>(relaxed = true)
    protected val albumTable = mockk<AlbumTable>(relaxed = true)
    private val songTable = mockk<SongTable>(relaxed = true)
    private val internal = mockk<DatabaseInitializer>(relaxed = true)

    @Before
    fun setup() {
        // S5 (offline gate, 2026-10-22): force the upsertSongInfo offline guard online -
        // these plain-JVM tests exercise the upsert body without a device context.
        upsertSongInfoNetworkCheck = { true }

        mockkObject(Database)
        coEvery { Database.upsert(any<Innertube.SongItem>()) } just runs
        val transaction = slot<SuspendFunction1<Database, Unit>>()
        coEvery { Database.transaction(capture(transaction)) } answers {
            runBlocking { transaction.captured(Database) }
        }
        every { Database.songArtistMapTable } returns songArtistMapTable
        every { Database.songAlbumMapTable } returns songAlbumMapTable
        every { Database.artistTable } returns artistTable
        every { Database.albumTable } returns albumTable
        every { Database.songTable } returns songTable

        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns internal
        every { internal.transactionExecutor } returns Executor { it.run() }

        mockkStatic("app.n_zik.innertube.requests.playback.NextPageKt")
        mockkStatic("app.n_zik.innertube.requests.artist.ArtistInfoPageKt")
        mockkStatic("app.n_zik.innertube.requests.search.SearchPageKt")
        mockkObject(YtMusic)

        coEvery { Innertube.guestSearchItems<Innertube.VideoItem>(any(), any(), any()) } returns null
        coEvery { Innertube.searchPage<Innertube.VideoItem>(any(), any(), any()) } returns null
    }

    @After
    fun tearDown() {
        upsertSongInfoNetworkCheck = { NetworkQualityHelper.isNetworkConnected(appContext()) }
        unmockkAll()
    }

    @Suppress("UNCHECKED_CAST")
    private fun nextPageResult(value: Result<Innertube.NextPage>): Result<Innertube.NextPage>? =
        Result.success(value) as Result<Innertube.NextPage>?

    @Suppress("UNCHECKED_CAST")
    protected fun artistPageResult(value: Result<Innertube.ArtistInfoPage>): Result<Innertube.ArtistInfoPage>? =
        Result.success(value) as Result<Innertube.ArtistInfoPage>?

    /** `YtMusic.getAlbum` returns a NON-nullable `Result<AlbumPage>`, so the intended `Result.success(page)` is delivered as-is: single wrap. */
    protected fun getAlbumResult(page: AlbumPage): Result<AlbumPage> =
        Result.success(page)

    /** A watch-next response whose single item points at [videoId]. */
    protected fun stubNextPage(videoId: String, requestVideoId: String = videoId) {
        val nextPage = Innertube.NextPage(
            itemsPage = Innertube.ItemsPage(
                items = listOf(songItem(videoId, "Some track")),
                continuation = null
            ),
            playlistId = null
        )
        coEvery { Innertube.nextPage(videoId = requestVideoId) } returns nextPageResult(Result.success(nextPage))
    }

    private fun songItem(videoId: String, title: String) =
        Innertube.SongItem(
            info = Innertube.Info(
                name = title,
                endpoint = NavigationEndpoint.Endpoint.Watch(videoId = videoId)
            ),
            authors = emptyList(),
            album = null,
            durationText = null,
            thumbnail = null
        )

    protected fun artistPage(name: String?, thumbnailUrl: String?) =
        Innertube.ArtistInfoPage(
            name = name,
            description = null,
            subscriberCountText = null,
            thumbnail = thumbnailUrl?.let { Thumbnail(url = it, height = null, width = null) },
            shuffleEndpoint = null,
            radioEndpoint = null,
            songs = null,
            songsEndpoint = null,
            albums = null,
            albumsEndpoint = null,
            singles = null,
            singlesEndpoint = null,
            playlists = null
        )

    protected fun albumPage(
        albumId: String,
        title: String?,
        thumbnailUrl: String?,
        authorNames: List<String>,
        year: String?,
        trackVideoIds: List<String>
    ): AlbumPage = AlbumPage(
        album = Innertube.AlbumItem(
            info = Innertube.Info(
                name = title,
                endpoint = NavigationEndpoint.Endpoint.Browse(browseId = albumId)
            ),
            authors = authorNames.map {
                Innertube.Info(
                    name = it,
                    endpoint = NavigationEndpoint.Endpoint.Browse(browseId = "UC_$it")
                )
            },
            year = year,
            thumbnail = thumbnailUrl?.let { Thumbnail(url = it, height = null, width = null) }
        ),
        songs = trackVideoIds.map { songItem(it, "Track $it") },
        otherVersions = emptyList(),
        url = "https://music.youtube.com/playlist?list=PL_$albumId",
        description = null,
        songsComplete = true,
    )
}
