package app.n_zik.android.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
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

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.preferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class YouTubeImportTargetTest {
    @Before
    fun isolateProfile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        mockkStatic(::isYouTubeSyncEnabled, ::canImportFromYTM, ::appContext)
        every { appContext() } returns context
        every { isYouTubeSyncEnabled() } returns false
        every { canImportFromYTM() } returns false
    }

    @After
    fun restore() {
        unmockkStatic(::isYouTubeSyncEnabled, ::canImportFromYTM, ::appContext)
    }

    @Test
    fun `disabled sync blocks every import even when forced`() = runTest {
        assertFalse(importYTMSubscribedChannels(force = true, showDetails = false))
        assertFalse(importYTMLikedAlbums(force = true, showDetails = false))
        assertFalse(importYTMPlaylists(force = true, showDetails = false))
        assertFalse(importYTMLibrarySongsWork(force = true, showDetails = false))
        assertFalse(importYTMUploadedSongsWork(force = true, showDetails = false))
        assertFalse(importYTMUploadedAlbumsWork(force = true, showDetails = false))
        assertFalse(importYTMEpisodesForLaterWork(force = true, showDetails = false))
        verify(exactly = 7) { isYouTubeSyncEnabled() }
        verify(exactly = 0) { canImportFromYTM() }
    }

    @Test
    fun `forced imports respect the account sync direction`() {
        every { isYouTubeSyncEnabled() } returns true
        for (collection in YouTubeImportTarget.entries) {
            assertFalse(collection.canStart(force = true))
        }
        every { canImportFromYTM() } returns true
        for (collection in YouTubeImportTarget.entries) {
            assertTrue(collection.canStart(force = true))
        }
        verify(exactly = 0) { isSyncCooldownElapsedFor(any()) }
    }

    @Test
    fun `automatic imports respect the background guard and separate preferences and cooldowns`() {
        val preferences = appContext().preferences
        val expected = mapOf(
            "artists" to "autosyncArtists",
            "albums" to "autosyncAlbums",
            "playlists" to "autosyncPlaylists",
            "librarySongs" to "syncImportLibrarySongs",
            "uploadedSongs" to "syncImportUploadedSongs",
            "uploadedAlbums" to "syncImportUploadedAlbums",
            "episodes" to "syncImportEpisodes",
        )
        assertEquals(expected, YouTubeImportTarget.entries.associate { it.feature to it.preferenceKey })
        every { isYouTubeSyncEnabled() } returns true
        every { canImportFromYTM() } returns true
        every { isBackgroundGuardActive() } returns false
        every { isSyncCooldownElapsedFor(any()) } returns true
        every { setLastSyncTimeFor(any()) } returns Unit
        for (collection in YouTubeImportTarget.entries) {
            val key = expected.getValue(collection.feature)
            preferences.edit().remove(key).commit()
            assertFalse(collection.canStart(force = false))
            preferences.edit().putBoolean(key, true).commit()
            assertTrue(collection.canStart(force = false))
            collection.markCompleted()
            verify(exactly = 1) { setLastSyncTimeFor(collection.feature) }
            every { isSyncCooldownElapsedFor(collection.feature) } returns false
            assertFalse(collection.canStart(force = false))
        }
        every { isSyncCooldownElapsedFor(any()) } returns true
        every { isBackgroundGuardActive() } returns true
        for (collection in YouTubeImportTarget.entries) {
            assertFalse(collection.canStart(force = false))
        }
    }
}
