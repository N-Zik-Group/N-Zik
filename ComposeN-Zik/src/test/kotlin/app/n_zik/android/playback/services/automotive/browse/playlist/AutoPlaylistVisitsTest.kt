package app.n_zik.android.playback.services.automotive.browse.playlist

import android.content.Context
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.feature.podcast.components.repairEditablePodcastOrigins
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.PlaylistTable
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.coroutines.NzikDispatchers

class AutoPlaylistVisitsTest {
    @Test
    fun `only first source subscription or reopening starts a refresh`() {
        val visits = AutoPlaylistVisits<String>()
        assertNull(visits.enter("car", "playlist/42/on_device"))
        assertNull(visits.enter("car", "playlist/VLRemote"))
        assertEquals(42L, visits.enter("car", "playlist/42"))
        assertNull(visits.enter("car", "playlist/42"))
        assertNull(visits.enter("car", "playlist/42/all"))
        assertEquals(42L, visits.enter("other", "playlist/42"))

        visits.leave("car", "playlist/42")
        assertFalse(visits.contains("car", "playlist/42"))
        assertTrue(visits.contains("car", "playlist/42/all"))
        assertNull(visits.enter("car", "playlist/42"))
        visits.leave("car")
        assertEquals(42L, visits.enter("car", "playlist/42/all"))
        assertNull(visits.enter("other", "playlist/42"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `pending refresh coalesces per profile and passes invalidated access to podcast repair`() = runTest {
        val context = mockk<Context>()
        val table = mockk<PlaylistTable>()
        val playlist = Playlist(id = 42L, name = "Podcast", browseId = "MPSPsource")
        val firstOwner = ProfileStorageIdentity("first", "generation")
        val secondOwner = ProfileStorageIdentity("second", "generation")
        var boundOwner = firstOwner
        var firstAccess = true
        val releaseFirstRead = CompletableDeferred<Unit>()
        val reads = mutableListOf<String>()
        val repairAccess = mutableListOf<Boolean>()

        mockkObject(Database, ProfileWorkOwner, NzikDispatchers)
        mockkStatic(::boundProcessStorageIdentity, ::repairEditablePodcastOrigins)
        try {
            every { boundProcessStorageIdentity() } answers { boundOwner }
            every { ProfileWorkOwner.isBound(context, any()) } returns true
            every { NzikDispatchers.DATA } returns StandardTestDispatcher(testScheduler)
            every { Database.playlistTable } returns table
            every { table.findById(playlist.id) } returns flow {
                val owner = boundOwner
                reads += owner.id
                if (owner == firstOwner) releaseFirstRead.await()
                emit(playlist)
            }
            coEvery { repairEditablePodcastOrigins(playlist, any(), null) } coAnswers {
                repairAccess += secondArg<() -> Boolean>().invoke()
            }

            val refresh = AutoPlaylistVisitRefresh(context, Database, this)
            refresh.refresh(playlist.id, firstOwner.id) { firstAccess }
            testScheduler.runCurrent()
            refresh.refresh(playlist.id, firstOwner.id) { firstAccess }
            testScheduler.runCurrent()
            assertEquals(listOf(firstOwner.id), reads)

            firstAccess = false
            boundOwner = secondOwner
            refresh.refresh(playlist.id, secondOwner.id) { true }
            testScheduler.runCurrent()
            assertEquals(listOf(firstOwner.id, secondOwner.id), reads)
            assertEquals(listOf(true), repairAccess)

            releaseFirstRead.complete(Unit)
            testScheduler.runCurrent()
            assertEquals(listOf(true, false), repairAccess)
        } finally {
            releaseFirstRead.complete(Unit)
            testScheduler.runCurrent()
            unmockkStatic(::boundProcessStorageIdentity, ::repairEditablePodcastOrigins)
            unmockkObject(Database, ProfileWorkOwner, NzikDispatchers)
        }
    }
}
