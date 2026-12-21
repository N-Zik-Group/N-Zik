package app.n_zik.android.playback.services.automotive.session.library

import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.home.screen.ondevice.LocalSongRefreshRequests
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SavedPlaylistSongMetadata
import app.n_zik.android.data.database.tables.SongPlaylistMapTable

@OptIn(ExperimentalCoroutinesApi::class)
class AutoSavedPlaylistObserverTest {
    @Test
    fun `a different profile replaces the prior detail queries and drops its initial refresh revision`() = runTest {
        val firstSong = SavedPlaylistSongMetadata("song", "First title", null, null, null, null)
        val secondSong = firstSong.copy(title = "Second title")
        val firstMetadata = MutableStateFlow(listOf(firstSong))
        val secondMetadata = MutableStateFlow(listOf(secondSong))
        val refreshRequests = LocalSongRefreshRequests()
        val notifications = mutableListOf<String>()
        val metadataTable = mockk<SongPlaylistMapTable>()
        every { metadataTable.observeSavedPlaylistSongMetadata(setOf(1L, 2L)) } returns firstMetadata
        every { metadataTable.observeSavedPlaylistSongMetadata(setOf(3L)) } returns secondMetadata
        var activeProfile = "first"

        mockkObject(Database)
        val observer = AutoSavedPlaylistObserver(
            backgroundScope,
            Database,
            activeProfile = { activeProfile },
            refreshRequests = refreshRequests,
            metadataDispatcher = StandardTestDispatcher(testScheduler),
        )
        try {
            every { Database.songPlaylistMapTable } returns metadataTable
            every { Database.observeSavedPlaylistChanges() } returns emptyFlow()
            observer.start { notifications.add(it) }
            observer.recordBrowse("first", "playlist/1")
            observer.recordBrowse("first", "playlist/2/all")
            runCurrent()
            assertEquals(1, firstMetadata.subscriptionCount.value)
            assertEquals(emptyList<String>(), notifications)

            firstMetadata.value = listOf(firstSong.copy(title = "Updated first title"))
            runCurrent()
            assertEquals(listOf("first"), notifications)

            activeProfile = "second"
            refreshRequests.request("second")
            observer.recordBrowse("second", "playlist/3")
            observer.recordBrowse("first", "playlist/1")
            runCurrent()
            assertEquals(0, firstMetadata.subscriptionCount.value)
            assertEquals(1, secondMetadata.subscriptionCount.value)
            assertEquals(listOf("first"), notifications)

            firstMetadata.value = listOf(firstSong)
            refreshRequests.request("first")
            runCurrent()
            assertEquals(listOf("first"), notifications)

            secondMetadata.value = listOf(secondSong.copy(title = "Updated second title"))
            runCurrent()
            refreshRequests.request("second")
            runCurrent()
            assertEquals(listOf("first", "second", "second"), notifications)

            observer.stop()
            runCurrent()
            assertEquals(0, secondMetadata.subscriptionCount.value)
        } finally {
            observer.stop()
            runCurrent()
            unmockkObject(Database)
        }
    }
}
