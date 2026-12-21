package app.n_zik.android.feature.search.screen.links

import android.net.Uri
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import androidx.navigation.NavController
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playlist.playlistPage
import io.mockk.every
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Remote album lookup must leave Main, and navigation must run on Main. */
@OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
class GoToLinkResolveOffMainTest {

    private val mainThreadDispatcher = newSingleThreadContext("go-to-link-test-main")

    private lateinit var mainThreadName: String

    // Coroutine debug IDs vary even when the thread stays the same.
    private fun baseThreadName(name: String?) = name?.substringBefore(" @coroutine")

    @BeforeEach
    fun setup() {
        Dispatchers.setMain(mainThreadDispatcher)
        mainThreadName = checkNotNull(baseThreadName(
            runBlocking { withContext(mainThreadDispatcher) { Thread.currentThread().name } }
        ))
        mockkStatic("app.n_zik.innertube.requests.playlist.PlaylistPageKt")
        mockkStatic(Uri::class)
        every { Uri.encode(any<String>()) } answers {
            URLEncoder.encode(firstArg<String>(), StandardCharsets.UTF_8.name()).replace("+", "%20")
        }
    }

    @AfterEach
    fun teardown() {
        Dispatchers.resetMain()
        mainThreadDispatcher.close()
        unmockkAll()
    }

    private fun mockUri(pathSegments: List<String>, queryParams: Map<String, String> = emptyMap(), lastPathSegment: String? = null): Uri {
        val uri = mockk<Uri>()
        every { uri.pathSegments } returns pathSegments
        every { uri.lastPathSegment } returns (lastPathSegment ?: pathSegments.lastOrNull())
        every { uri.host } returns null
        queryParams.forEach { (key, value) -> every { uri.getQueryParameter(key) } returns value }
        return uri
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> resultAnswerFor(value: Result<T>): Result<T> = Result.success(value) as Result<T>

    @Test
    fun `resolveGoToLink navigates to the artist route on Main for a channel deep link`() = runBlocking {
        val uri = mockUri(pathSegments = listOf("channel", "UC123"), lastPathSegment = "UC123")
        val navController = mockk<NavController>(relaxed = true)
        var navigateThreadName: String? = null
        every { navController.navigate(route = "${NavRoutes.artist.name}/UC123") } answers {
            navigateThreadName = Thread.currentThread().name
        }

        withContext(NzikDispatchers.DATA) {
            resolveGoToLink(uri, navController, binder = null)
        }

        verify(exactly = 1) { navController.navigate(route = "${NavRoutes.artist.name}/UC123") }
        assertEquals(mainThreadName, baseThreadName(navigateThreadName))
    }

    @Test
    fun `resolveGoToLink navigates to the search results route on Main for a search deep link`() = runBlocking {
        val uri = mockUri(pathSegments = listOf("search"), queryParams = mapOf("q" to "hello"))
        val navController = mockk<NavController>(relaxed = true)
        var navigateThreadName: String? = null
        every { navController.navigate(route = "${NavRoutes.searchResults.name}/hello") } answers {
            navigateThreadName = Thread.currentThread().name
        }

        withContext(NzikDispatchers.DATA) {
            resolveGoToLink(uri, navController, binder = null)
        }

        verify(exactly = 1) { navController.navigate(route = "${NavRoutes.searchResults.name}/hello") }
        assertEquals(mainThreadName, baseThreadName(navigateThreadName))
    }

    @Test
    fun `resolveGoToLink navigates to the playlist route on Main for a non-album playlist id`() = runBlocking {
        val uri = mockUri(pathSegments = listOf("playlist"), queryParams = mapOf("list" to "PL999"))
        val navController = mockk<NavController>(relaxed = true)
        var navigateThreadName: String? = null
        every { navController.navigate(route = "${NavRoutes.playlist.name}/VLPL999") } answers {
            navigateThreadName = Thread.currentThread().name
        }

        withContext(NzikDispatchers.DATA) {
            resolveGoToLink(uri, navController, binder = null)
        }

        verify(exactly = 1) { navController.navigate(route = "${NavRoutes.playlist.name}/VLPL999") }
        assertEquals(mainThreadName, baseThreadName(navigateThreadName))
    }

    @Test
    fun `resolveGoToLink opens the exact playlist on Main if the album edition is unverified`() = runBlocking {
        val uri = mockUri(pathSegments = listOf("playlist"), queryParams = mapOf("list" to "OLAK5uy_abc"))
        val navController = mockk<NavController>(relaxed = true)
        var navigateThreadName: String? = null
        var dataThreadNameDuringNetworkCall: String? = null
        every { navController.navigate(route = "${NavRoutes.playlist.name}/VLOLAK5uy_abc") } answers {
            navigateThreadName = Thread.currentThread().name
        }
        val songItem = Innertube.SongItem(
            info = null,
            authors = null,
            album = Innertube.Info(name = null, endpoint = NavigationEndpoint.Endpoint.Browse(browseId = "albumBrowseId")),
            durationText = null,
            thumbnail = null,
        )
        val page = Innertube.PlaylistOrAlbumPage(
            title = null,
            authors = null,
            year = null,
            thumbnail = null,
            url = null,
            songsPage = Innertube.ItemsPage(items = listOf(songItem), continuation = null),
            otherVersions = null,
            description = null,
            otherInfo = null,
        )
        coEvery { Innertube.playlistPage(browseId = "VLOLAK5uy_abc") } answers {
            dataThreadNameDuringNetworkCall = Thread.currentThread().name
            resultAnswerFor(Result.success(page))
        }

        withContext(NzikDispatchers.UI) {
            resolveGoToLink(uri, navController, binder = null)
        }

        verify(exactly = 1) { navController.navigate(route = "${NavRoutes.playlist.name}/VLOLAK5uy_abc") }
        assertEquals(mainThreadName, baseThreadName(navigateThreadName))
        val networkThreadName = checkNotNull(baseThreadName(dataThreadNameDuringNetworkCall)) {
            "Expected the album playlist request to run"
        }
        assertNotEquals(mainThreadName, networkThreadName, "Album lookup must run off Main")
    }
}
