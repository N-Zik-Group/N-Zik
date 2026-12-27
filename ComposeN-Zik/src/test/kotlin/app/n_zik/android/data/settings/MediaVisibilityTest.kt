package app.n_zik.android.data.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.intercept.Interceptor
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.core.coil.request.MediaArtworkInterceptor
import app.n_zik.android.data.database.writes.validateLibraryArtwork
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.design.theme.options.HomeItemSize
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.integration.bridge.library.ArtworkRelay
import app.n_zik.android.integration.bridge.library.ArtworkResult
import app.n_zik.android.integration.bridge.library.ArtworkUrls
import app.n_zik.android.integration.bridge.state.BridgeStateHub
import app.n_zik.android.integration.bridge.state.PlayerSample
import app.n_zik.android.integration.bridge.state.TrackMapping

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MediaVisibilityTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun bind() {
        MediaVisibility.bind(context)
    }

    @After
    fun clear() {
        context.preferences.edit().remove(hideMediaKey).commit()
        setActiveProfile(DEFAULT_PROFILE_ID, context)
        context.preferences.edit().remove(hideMediaKey).commit()
        MediaVisibility.bind(context)
    }

    @Test
    fun `existing profiles stay visible and the active profile owns the setting`() {
        assertFalse(MediaVisibility.hidden)
        val before = MediaVisibility.current
        context.preferences.edit().putBoolean(hideMediaKey, true).commit()
        assertTrue(MediaVisibility.hidden)
        assertFalse(before.permitsMedia())
        assertTrue(setActiveProfile("isolated", context))
        assertFalse(MediaVisibility.hidden)
        val second = MediaVisibility.current
        assertTrue(setActiveProfile(DEFAULT_PROFILE_ID, context))
        assertTrue(MediaVisibility.hidden)
        assertFalse(second.permitsMedia())
        context.preferences.edit().putBoolean(hideMediaKey, false).commit()
        assertTrue(MediaVisibility.current.permitsMedia())
        assertFalse(before.permitsMedia())
    }

    @Test
    fun `hidden requests cannot reach caches and a late success cannot survive a hide and restore`() = runTest {
        val interceptor = MediaArtworkInterceptor()
        val chain = mockk<Interceptor.Chain>()
        val request = ImageRequest.Builder(context).data("content://example.invalid/art").build()
        every { chain.request } returns request
        context.preferences.edit().putBoolean(hideMediaKey, true).commit()
        assertTrue(runCatching { interceptor.intercept(chain) }.exceptionOrNull() is CancellationException)
        coVerify(exactly = 0) { chain.proceed() }
        context.preferences.edit().putBoolean(hideMediaKey, false).commit()
        val decoded = mockk<SuccessResult>()
        coEvery { chain.proceed() } coAnswers {
            context.preferences.edit().putBoolean(hideMediaKey, true).commit()
            context.preferences.edit().putBoolean(hideMediaKey, false).commit()
            decoded
        }
        assertTrue(runCatching { interceptor.intercept(chain) }.exceptionOrNull() is CancellationException)
        coEvery { chain.proceed() } returns decoded
        assertTrue(interceptor.intercept(chain) === decoded)
    }

    @Test
    fun hiddenArtworkKeepsDurableSourcesAndRedactsBridgeMetadataAndSnapshots() {
        val file = "file:///missing/cover.jpg"
        fun track() = TrackMapping.track("track", "Title", "Artist", true, null, false, false, artworkUrl = file)
        val hub = BridgeStateHub()
        hub.submit(PlayerSample.EMPTY.copy(queue = listOf(track())))
        assertTrue(hub.snapshot().queue.single().isCustomArtwork)
        context.preferences.edit().putBoolean(hideMediaKey, true).commit()
        assertEquals(file, validateLibraryArtwork(file, "track"))
        val relay = ArtworkRelay({ error("unexpected network read") }, { error("unexpected local read") })
        for (source in listOf(file, "content://test/cover", "https://example.invalid/cover")) {
            assertFalse(ArtworkUrls.hasArtwork(source))
            assertEquals(ArtworkResult.NotFound, relay.relay(source, 128))
        }
        for (item in listOf(track(), hub.snapshot().queue.single())) {
            assertFalse(item.hasArtwork)
            assertFalse(item.isCustomArtwork)
        }
    }

    @Test
    fun libraryLayoutsAreIndependentAcrossPreferenceReadsAndInvalidEntriesUseExistingDefaults() {
        val songs = Preference.HOME_SONGS_DISPLAY
        val artist = Preference.HOME_ARTIST_DISPLAY
        val album = Preference.HOME_ALBUM_DISPLAY
        val library = Preference.HOME_LIBRARY_DISPLAY
        val songsSize = Preference.HOME_SONGS_ITEM_SIZE
        val artistSize = Preference.HOME_ARTIST_ITEM_SIZE
        val layouts = listOf(songs, artist, album, library)
        val prefs = context.getSharedPreferences("isolated-layouts", Context.MODE_PRIVATE)
        assertEquals(LibraryDisplay.STANDARD, songs.default)
        for (key in layouts.drop(1)) assertEquals(LibraryDisplay.GRID, key.default)
        assertEquals("AristItemSizeEnum", artistSize.key)
        assertEquals(listOf(100, 130, 160), HomeItemSize.entries.map { it.size })
        prefs.edit().apply {
            putString(songs.key, LibraryDisplay.GRID.name)
            putString(artist.key, LibraryDisplay.COMPACT.name)
            putString(album.key, LibraryDisplay.STANDARD.name)
            putString(library.key, LibraryDisplay.DETAILED.name)
            putString(songsSize.key, HomeItemSize.MEDIUM.name)
            putString(artistSize.key, HomeItemSize.BIG.name)
        }.commit()
        val restored = context.getSharedPreferences("isolated-layouts", Context.MODE_PRIVATE)
        assertEquals(LibraryDisplay.entries.toList(), layouts.map { restored.getEnum(it.key, it.default) })
        assertEquals(HomeItemSize.MEDIUM, restored.getEnum(songsSize.key, songsSize.default))
        assertEquals(HomeItemSize.BIG, restored.getEnum(artistSize.key, artistSize.default))
        restored.edit().apply {
            layouts.forEach { putString(it.key, "unknown") }
            putString(songsSize.key, "unknown")
        }.commit()
        layouts.forEach { assertEquals(it.default, restored.getEnum(it.key, it.default)) }
        assertEquals(HomeItemSize.SMALL, restored.getEnum(songsSize.key, songsSize.default))
        assertEquals(HomeItemSize.BIG, restored.getEnum(artistSize.key, artistSize.default))
    }

}
