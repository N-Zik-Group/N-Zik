package app.n_zik.android.feature.home.screen.auto

import android.app.Application
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

import app.n_zik.android.feature.settings.dialog.home.buildSectionDefs
import app.n_zik.android.playback.services.automotive.browse.home.HOME_GROUP
import app.n_zik.android.playback.services.automotive.browse.pagination.PaginationHelper
import app.n_zik.android.playback.services.automotive.browse.handlers.isAutoHomeBrowsePreference
import app.n_zik.android.playback.services.automotive.browse.home.homeRailActions
import app.n_zik.android.playback.services.automotive.browse.home.inHomeGroup
import app.n_zik.android.playback.services.automotive.browse.home.visibleHomeSections
import app.n_zik.android.playback.services.automotive.models.selection.AutoSelectionStore
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.settings.quickPicksSectionOrderKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.discovery.HomePage

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AutoHomeShelvesTest {
    @Test
    fun `Auto respects phone section order and individual visibility changes`() {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("auto-home-test", 0)
        val access = buildSectionDefs().getValue("quick_access")
        assertTrue(buildSectionDefs().values.all {
            isAutoHomeBrowsePreference(it.preferenceKey)
        })
        prefs.edit().putString(quickPicksSectionOrderKey, """["history","quick_access","tips"]""")
            .putBoolean(access.preferenceKey, false).commit()
        assertEquals(listOf("history", "tips"), visibleHomeSections(prefs).take(2))
        assertTrue("quick_access" !in visibleHomeSections(prefs))
        prefs.edit().putBoolean(access.preferenceKey, true).commit()
        assertEquals(listOf("history", "quick_access", "tips"), visibleHomeSections(prefs).take(3))
    }

    @Test
    fun `large Home keeps both actions inside each visible rail without page folders`() {
        val context = RuntimeEnvironment.getApplication()
        val parent = AutoSessionConstants.ID_QUICK_PICKS
        val store = AutoSelectionStore(profile = { "test" }, browseGeneration = { 1L })
        val rows = listOf("access", "history").flatMap { key ->
            val rail = List(124) { index ->
                MediaItem.Builder().setMediaId("$key-$index").setMediaMetadata(
                    MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build()
                ).build().inHomeGroup(key, key)
            }
            store.capture(parent, homeRailActions(context, rail))
        }
        val visible = PaginationHelper.paginate(context, rows, parent, -1)
        assertEquals(252, visible.size)
        listOf(0, 126).forEach { start ->
            val play = visible[start].mediaId
            val shuffle = visible[start + 1].mediaId
            assertEquals(false, AutoMediaIdContract.parseScopedAction(play)?.shuffle)
            assertEquals(true, AutoMediaIdContract.parseScopedAction(shuffle)?.shuffle)
            assertEquals(visible[start + 2].mediaId, store.resolveAction(play)?.items?.first()?.mediaId)
            assertEquals(124, store.resolveAction(shuffle)?.items?.size)
        }
    }

    @Test
    fun `grid headings preserve identity and keep similarly named queues separate`() {
        val song = MediaItem.Builder().setMediaId("track").build()
        val rows = listOf("top", "history").map { song.inHomeGroup(it, "Music") }
        assertEquals(listOf("top", "history"), rows.map { it.mediaMetadata.extras?.getString(HOME_GROUP) })
        rows.forEach {
            assertEquals("track", it.mediaId)
            val extras = requireNotNull(it.mediaMetadata.extras)
            assertEquals("Music", extras.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE))
            assertEquals(MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
                extras.getInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_SINGLE_ITEM))
        }
    }

    private val artist = Innertube.Info("Artist", NavigationEndpoint.Endpoint.Browse(browseId = "artist"))
    private val album = Innertube.AlbumItem(
        Innertube.Info("New", NavigationEndpoint.Endpoint.Browse(browseId = "album")),
        listOf(artist), null, thumbnail = null,
    )
    private val song = Innertube.SongItem(
        Innertube.Info("Song", NavigationEndpoint.Endpoint.Watch(videoId = "song")), null, null, null, null,
    )

    private fun section(name: String, vararg items: Innertube.Item?) =
        HomePage.Section(name, null, null, null, items.toList())

    @Test
    fun `partial home retries without losing already usable rails on another failed request`() {
        val partial = HomePage(listOf(section("First", song)), emptyList(), isComplete = false)
        val next = HomePage(listOf(section("Second", album)), emptyList(), isComplete = false)
        assertTrue(partial.needsAutoRetry())
        assertEquals(partial, partial.recoverAutoHome(null))
        val accumulated = partial.recoverAutoHome(next)
        assertEquals(listOf("First", "Second"), accumulated?.sections?.map { it.title })
        val complete = next.copy(isComplete = true)
        val recovered = requireNotNull(accumulated.recoverAutoHome(complete))
        assertEquals(listOf("First", "Second"), recovered.sections.map { it.title })
        assertEquals(listOf(song, album), recovered.sections.flatMap { it.items })
        assertTrue(recovered.isComplete)
        assertTrue(!recovered.needsAutoRetry())
    }

    @Test
    fun `newer phone publication wins only its shelf while Auto is fetching`() {
        val old = HomePage(listOf(section("Old", song)), emptyList())
        val fresh = HomePage(listOf(section("Fresh", album)), emptyList())
        val charts = Innertube.ChartsPage(songs = listOf(song))
        val start = AutoPageCache()
        val published = start.publish(AutoHomePages(home = fresh), 10L)
        val cache = published.fetched(start, AutoHomePages(home = old, charts = charts), 20L)
        assertEquals(AutoHomePages(home = fresh, charts = charts), cache.fresh(20L))
        assertEquals(AutoHomePages(charts = charts), cache.fresh(60_010L))
        assertEquals(AutoHomePages(), cache.fresh(60_020L))
    }

    @Test
    fun `first phone snapshot equal to expired Auto content cannot block a pending refresh`() {
        val old = AutoHomePages(home = HomePage(listOf(section("Old", song)), emptyList()))
        val fresh = AutoHomePages(home = HomePage(listOf(section("Fresh", album)), emptyList()))
        val empty = AutoPageCache()
        val start = empty.fetched(empty, old, 0L)
        val published = start.publish(old, 60_001L)
        assertEquals(AutoHomePages(), published.fresh(60_001L))
        assertEquals(fresh, published.fetched(start, fresh, 60_002L).fresh(60_002L))
    }

    @Test
    fun `partial and identical phone snapshots never renew unrelated deadlines or restore stale data`() {
        val old = HomePage(listOf(section("Old", song)), emptyList())
        val fresh = HomePage(listOf(section("Fresh", album)), emptyList())
        val discover = Innertube.DiscoverPage(listOf(album), emptyList())
        val related = Innertube.RelatedPage(albums = listOf(album))
        val initial = AutoHomePages(home = old, discover = discover)
        val start = AutoPageCache().publish(initial, 0L)
            .publish(initial, 30_000L)
            .publish(AutoHomePages(related = related), 50_000L)
        assertEquals(initial.copy(related = related), start.fresh(59_999L))
        assertEquals(AutoHomePages(related = related), start.fresh(60_000L))
        val updated = start.fetched(start, AutoHomePages(home = fresh), 60_100L)
            .publish(initial.copy(related = related), 90_000L)
        assertEquals(AutoHomePages(home = fresh), updated.fresh(110_000L))
        assertEquals(AutoHomePages(), updated.fresh(120_100L))
    }

    @Test
    fun `matching sections merge in display order and generic rails retain their own titles`() {
        val explicit = song.copy(
            info = Innertube.Info("Restricted", NavigationEndpoint.Endpoint.Watch(videoId = "other")),
            explicit = true,
        )
        val podcast = Innertube.PlaylistItem(
            Innertube.Info("Podcast", NavigationEndpoint.Endpoint.Browse(browseId = "MPSP123")),
            null, null, null, thumbnail = null,
        )
        val pages = AutoHomePages(home = HomePage(
            listOf(
                section("Mixed for you", song, explicit, null),
                section("More mixed for you", song, album),
                section("Quick picks", song),
                section("Listen next", podcast),
                section("Incomplete", song.copy(info = null)),
                section("New shows", album),
            ),
            chips = emptyList(),
        ))
        val mixed = pages.rails("mixed_for_you", "Mix", parental = true).single()
        assertEquals("Mix", mixed.title)
        assertEquals(listOf("track:song", "album:album"), mixed.cards.map { it.key })
        assertEquals(3, pages.rails("mixed_for_you", "Mix", parental = false).single().cards.size)
        val generic = pages.rails("generic_ytm_sections", "Other", parental = false)
        assertEquals(listOf("Listen next", "New shows"), generic.map { it.title })
        assertEquals("podcast:MPSP123", generic.first().cards.single().key)
    }

    @Test
    fun `filtered discoveries preserve chart order and mood parameters`() {
        val endpoint = NavigationEndpoint.Endpoint.Browse(params = "a/b?c=x+y%", browseId = "genre")
        val pages = AutoHomePages(
            home = HomePage(emptyList(), listOf(Innertube.Chip("Pop", endpoint, null))),
            discover = Innertube.DiscoverPage(
                listOf(album), listOf(Innertube.Mood.Item("Rock", 0L, endpoint)),
            ),
            charts = Innertube.ChartsPage(
                artists = listOf(Innertube.ArtistItem(artist, null, thumbnail = null)),
                songs = listOf(song),
            ),
            related = Innertube.RelatedPage(albums = listOf(album)),
        )
        assertTrue(pages.rails("new_albums_artists", "Followed", false).isEmpty())
        assertEquals("album", pages.rails("new_albums_artists", "Followed", false, setOf("Artist"))
            .single().cards.single().id)
        assertEquals("album", pages.rails("related_albums", "Related", false).single().cards.single().id)
        assertEquals(listOf("track", "artist"), pages.rails("charts", "Charts", false).single().cards.map { it.type })
        for (id in listOf("moods", "moods_genres")) {
            val card = pages.rails(id, "Mood", false).single().cards.single()
            assertEquals("mood", card.type)
            assertEquals("genre", card.id.substringBefore('?'))
            assertEquals(endpoint.params, Uri.decode(card.id.substringAfter('?')))
        }
    }
}
