package app.n_zik.android.feature.home.screen.library

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.database.tables.HomeParentSong
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.feature.library.options.PlaylistsType
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.feature.home.screen.loadHomeParentSongs

// runBlocking bridges synchronous JUnit tests to the suspend song-loader contract.
class HomeLibraryPlaylistScopeTest {
    @Test fun `custom playlist positions can only be changed without a search filter`() {
        val custom = PlaylistSortBy.Custom
        val ascending = SortOrder.Ascending
        assertTrue(canReorderHomePlaylists("", custom, ascending, locked = false))
        assertFalse(canReorderHomePlaylists("science", custom, ascending, locked = false))
        assertFalse(canReorderHomePlaylists("", custom, ascending, locked = true))
        assertFalse(canReorderHomePlaylists("", custom, SortOrder.Descending, locked = false))
        assertFalse(canReorderHomePlaylists("", PlaylistSortBy.Name, ascending, locked = false))
    }

    private fun preview(id: Long, name: String, browseId: String? = null): PlaylistPreview =
        PlaylistPreview(Playlist(id = id, name = name, browseId = browseId), songCount = 1)

    private val podcast = preview(1, "Science podcast", "MPSPPL123")
    private val otherPodcast = preview(2, "Arts podcast", "MPSPPL456")
    private val remote = preview(3, "Science playlist", "VLPL789")
    private val local = preview(4, "Private local playlist")
    private val catalog = listOf(podcast, otherPodcast, remote, local)
    private val podcastScope = HomeLibraryPlaylistScope(
        PlaylistsType.YTPlaylist, YouTubeLibraryFilter.Podcasts, "", true, true,
        RewindPlaylists.Filter.All,
    )

    @Test fun `unselected delete targets contain only visible podcast rows and leave hidden local rows out`() {
        val targets = homeLibraryActionTargets(podcastScope.visible(catalog), emptyList(), selectionActive = false)
        assertEquals(listOf(1L, 2L), targets.map { it.playlist.id })
        assertTrue(targets.none { it.playlist.id == local.playlist.id || it.playlist.id == remote.playlist.id })
    }

    @Test fun `playback and export load only visible current-search playlist targets`() = runBlocking {
        val visible = podcastScope.copy(query = "SCIENCE").visible(catalog)
        val targets = homeLibraryActionTargets(visible, emptyList(), selectionActive = false)
        val requestedIds = mutableListOf<Long>()
        val songs = loadHomeParentSongs(targets.map { it.playlist.id }, load = { ids ->
            requestedIds.addAll(ids)
            ids.map { HomeParentSong(it.toString(), Song.makePlaceholder("episode-$it")) }
        })
        assertEquals(listOf(1L), requestedIds)
        assertEquals(listOf("episode-1"), songs.map { it.id })
    }

    @Test fun `hidden explicit selections neither act on hidden rows nor fall back to all visible rows`() {
        val visible = podcastScope.visible(catalog)
        assertTrue(homeLibraryActionTargets(visible, emptyList(), selectionActive = true).isEmpty())
        assertTrue(homeLibraryActionTargets(visible, listOf(local), selectionActive = true).isEmpty())
        assertEquals(listOf(2L), homeLibraryActionTargets(visible, listOf(otherPodcast, local), selectionActive = true).map { it.playlist.id })
        assertEquals(listOf(1L), homeLibraryActionTargets(visible, listOf(podcast), selectionActive = true).map { it.playlist.id })
    }

    @Test fun `song loading deduplicates shared episodes while retaining visible order`() = runBlocking {
        val songs = loadHomeParentSongs(listOf(2L, 1L), load = { ids ->
            ids.sorted().flatMap { id ->
                listOf(
                    HomeParentSong(id.toString(), Song.makePlaceholder("shared")),
                    HomeParentSong(id.toString(), Song.makePlaceholder("episode-$id")),
                )
            }
        })
        assertEquals(listOf("shared", "episode-2", "episode-1"), songs.map { it.id })
    }

    @Test fun `history only shows recorded playlists in last playback order and respects search`() {
        val history = podcastScope.copy(type = PlaylistsType.History)
        val ids = listOf(4L, 99L, 3L, 4L)
        val latest = history.visible(catalog, historyPlaylistIds = ids, lastPlayedOrder = SortOrder.Descending)
        assertEquals(listOf(local, remote), latest)
        assertEquals(latest.reversed(), history.visible(catalog, historyPlaylistIds = ids, lastPlayedOrder = SortOrder.Ascending))
        assertEquals(listOf(remote, local), history.visible(catalog, historyPlaylistIds = ids))
        assertEquals(listOf(remote), history.copy(query = "SCIENCE").visible(catalog, historyPlaylistIds = ids))
        assertTrue(history.visible(catalog).isEmpty())
        assertTrue(homeLibraryActionTargets(latest, listOf(podcast), selectionActive = true).isEmpty())
    }

    @Test fun `all includes pinned and rewind while their dedicated tabs filter`() {
        val month = preview(5, RewindPlaylists.monthlyName(2026, 10))
        val year = preview(6, RewindPlaylists.yearlyName(2026))
        val pinned = preview(7, "${PINNED_PREFIX}Pinned")
        val rows = catalog + month + year + pinned
        val all = podcastScope.copy(type = PlaylistsType.Playlist)
        assertEquals(rows, all.visible(rows))
        assertEquals(listOf(pinned), all.copy(type = PlaylistsType.PinnedPlaylist).visible(rows))
        assertEquals(listOf(year), all.copy(type = PlaylistsType.MonthlyPlaylist,
            rewindFilter = RewindPlaylists.Filter.Year).visible(rows))
        assertEquals(listOf(month), all.copy(type = PlaylistsType.MonthlyPlaylist,
            monthlyEnabled = true, yearlyEnabled = false).visible(rows))
        assertEquals(catalog + pinned, all.copy(rewindEnabled = false).visible(rows))
        assertEquals(catalog + year + pinned, all.copy(monthlyEnabled = false).visible(rows))
    }

    @Test fun `a generated Rewind keeps the ambiguous old row accessible in library projections`() {
        val name = RewindPlaylists.ALLTIME_NAME
        val legacy = preview(5, name)
        val generated = preview(6, name, RewindPlaylists.generatedSourceId(name))
        val all = podcastScope.copy(type = PlaylistsType.Playlist)

        assertEquals(listOf(local, legacy), all.visible(listOf(local, legacy)))
        val rows = listOf(local, legacy, generated)
        assertEquals(rows, all.visible(rows))
        assertEquals(listOf(legacy, generated), all.copy(type = PlaylistsType.MonthlyPlaylist).visible(rows))
    }

    @Test fun `on device shows scanned playlists in order while retaining pinned and search rules`() {
        val remotePlaylist = remote.copy(playlist = remote.playlist.copy(name = "Local remote", isYoutubePlaylist = true))
        val pinned = preview(7, "${PINNED_PREFIX}Local pinned")
        val missing = preview(8, "Local missing")
        val mixed = preview(9, "Local mixed").copy(songCount = 2)
        val scope = podcastScope.copy(type = PlaylistsType.OnDevice, query = "local")
        val rows = listOf(remotePlaylist, pinned, missing, mixed, local)
        val scanned = setOf(remotePlaylist.playlist.id, local.playlist.id, pinned.playlist.id, mixed.playlist.id)
        assertEquals(listOf(pinned, mixed, local), scope.visible(rows, scanned))
        assertTrue(scope.copy(query = "science").visible(rows, scanned).isEmpty())
        assertTrue(scope.visible(rows, emptySet()).isEmpty())
        assertEquals(rows, scope.copy(type = PlaylistsType.Playlist, query = "").visible(rows, scanned))
    }

    @Test fun `localized playlist labels drive the search and the visible action targets`() {
        val october = preview(5, RewindPlaylists.monthlyName(2026, 10))
        val september = preview(6, RewindPlaylists.monthlyName(2026, 9))
        val scope = podcastScope.copy(type = PlaylistsType.MonthlyPlaylist, query = " OCTOBRE 2026 ")
        val localizedNames = mapOf(
            october.playlist.name to "RÃ©trospective octobre 2026",
            september.playlist.name to "RÃ©trospective septembre 2026",
        )
        val matches = listOf(october, september).filter { scope.matchesName(it.playlist.name, localizedNames::getValue) }
        assertEquals(listOf(october), matches)
        assertEquals(listOf(october), homeLibraryActionTargets(matches, listOf(october, september), selectionActive = true))
    }

    @Test fun `device cards count only available tracks and sort by count with the library tie order`() {
        val mixed = preview(9, "Mixed").copy(songCount = 8)
        val available = preview(10, "Available").copy(songCount = 3)
        val tied = preview(11, "Tied").copy(songCount = 4)
        val missing = preview(12, "Missing")
        val previews = listOf(tied, available, mixed, missing)
        val counts = mapOf(mixed.playlist.id to 1, tied.playlist.id to 1, available.playlist.id to 3)
        val mixedDevice = mixed.copy(songCount = 1)
        val tiedDevice = tied.copy(songCount = 1)

        assertEquals(
            listOf(tiedDevice, available, mixedDevice),
            projectDevicePlaylistPreviews(previews, counts, songCountSortOrder = null),
        )
        assertEquals(
            listOf(mixedDevice, tiedDevice, available),
            projectDevicePlaylistPreviews(previews, counts, SortOrder.Ascending),
        )
        assertEquals(
            listOf(available, tiedDevice, mixedDevice),
            projectDevicePlaylistPreviews(previews, counts, SortOrder.Descending),
        )
    }
}
