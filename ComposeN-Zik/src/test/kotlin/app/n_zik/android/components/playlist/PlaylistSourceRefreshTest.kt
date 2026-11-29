package app.n_zik.android.components.playlist

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import app.n_zik.android.enums.FontType
import app.n_zik.android.ui.components.SwipeableContent
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.models.Playlist
import app.n_zik.android.utils.preferences
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.components.tab.Radio
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.R
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.DatabaseInitializer
import app.n_zik.android.core.database.editStoredPlaylistMembership
import app.n_zik.android.core.database.findMusicBookmarkByBrowseId
import app.n_zik.android.core.database.findMusicBookmarkRows
import app.n_zik.android.core.database.canEditStoredPlaylistMembership
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.intents.RewindPlaylistNotificationTarget
import app.n_zik.android.intents.resolveRewindPlaylistNotification
import app.n_zik.android.components.image.PosixAtomicFileShadow
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.utils.playlist.PlaylistRefreshPreferences
import app.n_zik.android.utils.playlist.importSongsToPlaylist
import app.n_zik.android.models.Song
import app.n_zik.android.utils.syncPushPlaylistKey
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.playlistYouTubeAccount
import app.n_zik.android.utils.publishIfPlaylistStillLocal
import app.n_zik.android.utils.pushYTMSavedEpisodes
import app.n_zik.android.utils.SyncDetailCapture
import app.n_zik.android.utils.SyncStatusDetail
import app.n_zik.android.enums.PlaylistSongSortBy
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.ui.components.themed.Synchronize
import io.mockk.every
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.Runs
import io.mockk.just
import io.mockk.verify
import io.mockk.unmockkAll
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.YouTubeSession
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.requests.PlaylistContinuationPage
import app.n_zik.innertube.requests.PlaylistPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [PosixAtomicFileShadow::class])
// JUnit entrypoints synchronously bridge Room's suspend transaction API.
@androidx.media3.common.util.UnstableApi
class PlaylistSourceRefreshTest {
    @Test fun `matching a local import transfers its protection to the matched video`() {
        val prior = PlaylistSourceSnapshot(
            songIds = setOf("remote", "matched"),
            localAdditions = setOf("spotify", "another"),
        )
        val matched = prior.replaceLocalAddition("spotify", "matched")
        assertEquals(setOf("matched", "another"), matched.localAdditions)
        assertEquals(prior.songIds, matched.songIds)
        assertEquals(matched, matched.replaceLocalAddition("remote", "replacement"))
    }
    @get:Rule val compose = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: DatabaseInitializer

    @Before fun setup() {
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns context
        Dependencies.init(application)
        context.preferences.edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, DatabaseInitializer::class.java)
            .allowMainThreadQueries().build()
        mockkObject(DatabaseInitializer.Companion)
        every { DatabaseInitializer.Instance } returns db
        mockkStatic(::isYouTubeSyncEnabled)
        every { isYouTubeSyncEnabled() } returns false
    }

    @After fun cleanup() {
        context.preferences.edit().clear().commit()
        unmockkAll()
        db.close()
    }

    @Test fun `two publication requests create only one remote mirror for a queued local ID`() = runBlocking {
        val playlistId = db.playlistTable.insert(Playlist(name = "New playlist"))
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var creations = 0
        val first = async {
            publishIfPlaylistStillLocal(playlistId) { local ->
                creations++
                started.complete(Unit)
                finish.await()
                db.playlistTable.update(local.copy(browseId = "VLPLfirst", isYoutubePlaylist = true))
            }
        }
        started.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) {
            publishIfPlaylistStillLocal(playlistId) { creations++ }
        }
        finish.complete(Unit)
        assertTrue(first.await())
        assertFalse(second.await())
        assertEquals(1, creations)
    }

    @Test fun `detail import opens in source order and preserves the sort of an existing destination`() = runBlocking {
        mockkObject(Toaster)
        every { Toaster.done() } just Runs
        val source = Playlist(name = "Nonalphabetical", browseId = "VLPLsource")
        val songs = listOf("Z", "A").map { Song.makePlaceholder(it) }
        requireNotNull(launchLoadedPlaylistImport(context, source, songs)).join()
        val imported = db.playlistTable.getAll().single()
        val key = "PlaylistSongsSortBy_${imported.id}"
        assertEquals(listOf("Z", "A"), ids(imported))
        assertEquals(PlaylistSongSortBy.Custom.name, context.preferences.getString(key, null))

        context.preferences.edit().putString(key, PlaylistSongSortBy.Title.name).commit()
        requireNotNull(launchLoadedPlaylistImport(context, imported, listOf(Song.makePlaceholder("M")))).join()
        assertEquals(PlaylistSongSortBy.Title.name, context.preferences.getString(key, null))
    }

    @Test fun `saved episode push resolves both aliases and counts confirmed writes`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        mockkStatic(::isNetworkConnected)
        every { isNetworkConnected(context) } returns true
        val session = YouTubeSession("SAPISID=test", null, "test-account", "0")
        every { playlistYouTubeAccount() } returns session
        mockkObject(YtMusic)
        val publisher = mockk<YtMusic.PlaylistPublisher>()
        coEvery { YtMusic.withPlaylistPublisher<Boolean>(session, any()) } coAnswers {
            secondArg<suspend YtMusic.PlaylistPublisher.() -> Boolean>().invoke(publisher)
        }

        val detail = SyncDetailCapture()
        suspend fun push() = kotlinx.coroutines.withContext(detail) { pushYTMSavedEpisodes(force = true) }
        assertFalse(push())
        assertEquals(SyncStatusDetail.Text(R.string.sync_saved_episodes_playlist_missing), detail.detail)
        val video = "aBcDeFg_-12"
        coEvery { publisher.append("SE", video) } returns Result.success(null)
        val row = saved("VLSE", editable = true)
        Database.mapIgnore(row, media(video))
        assertTrue(push())
        assertEquals(SyncStatusDetail.PushResult(1, 0), detail.detail)

        db.playlistTable.update(row.copy(browseId = "SE"))
        coEvery { publisher.append("SE", video) } returns Result.failure(IllegalStateException("Edit rejected"))
        assertFalse(push())
        assertEquals(SyncStatusDetail.PushResult(0, 1), detail.detail)
        coVerify(exactly = 2) { publisher.append("SE", video) }
    }

    private fun media(id: String) = MediaItem.Builder().setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(id).build()).build()

    private fun remoteSong(id: String, occurrence: String? = null) = Innertube.SongItem(
        info = Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = null, album = null, durationText = null, thumbnail = null, setVideoId = occurrence,
    )

    private fun remotePage(vararg tracks: Innertube.SongItem, continuation: String? = null) =
        PlaylistPage(mockk(), null, tracks.toList(), continuation, null, isEditable = true)

    private fun saved(id: String = "PLsource", editable: Boolean = false): Playlist = runBlocking {
        val row = Playlist(name = "Saved", browseId = id, isEditable = editable)
        return@runBlocking row.copy(id = db.playlistTable.insert(row))
    }

    private fun ids(playlist: Playlist) = runBlocking { db.songPlaylistMapTable.songsByPositionDirect(playlist.id).map { it.id } }

    @Test fun `rewind notification opens only the current generated playlist in its original profile`() = runBlocking {
        val name = RewindPlaylists.yearlyName(2025)
        val source = RewindPlaylists.generatedSourceId(name)
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        val original = Playlist(name = name, browseId = source)
        val originalId = db.playlistTable.insert(original)
        val target = RewindPlaylistNotificationTarget(originalId, source, owner)
        assertEquals(originalId, resolveRewindPlaylistNotification(context, target))

        db.playlistTable.delete(original.copy(id = originalId))
        db.playlistTable.insert(Playlist(name = name))
        val regeneratedId = db.playlistTable.insert(original)
        assertEquals(regeneratedId, resolveRewindPlaylistNotification(context, target))
        assertNull(resolveRewindPlaylistNotification(context, RewindPlaylistNotificationTarget(originalId)))
        assertNull(resolveRewindPlaylistNotification(context, target.copy(owner = owner.copy(generation = "another"))))
        db.playlistTable.insert(original)
        assertNull(resolveRewindPlaylistNotification(context, target))
    }

    @Test fun `complete source updates membership and retains local survivor order`() = runBlocking {
        val row = saved()
        val other = saved("PLother")
        Database.mapIgnore(row, media("b"), media("a"), media("removed"))
        Database.mapIgnore(other, media("removed"))
        assertTrue(refreshPlaylistSource(row) { listOf(media("a"), media("new"), media("b")) })
        assertEquals(listOf("b", "a", "new"), ids(row))
        assertEquals(listOf("removed"), ids(other))
        assertEquals(row, db.playlistTable.getAll().first { it.id == row.id })
    }

    @Test fun `refresh keeps the original date added order for surviving tracks`() = runBlocking {
        val row = saved()
        Database.mapIgnore(row, media("first"), media("second"), media("removed"))
        db.songPlaylistMapTable.updatePosition(row.id, "first", 2)
        db.songPlaylistMapTable.updatePosition(row.id, "second", 0)

        assertTrue(refreshPlaylistSource(row) { listOf(media("first"), media("new"), media("second")) })

        assertEquals(listOf("second", "first", "new"), ids(row))
        assertEquals(listOf("first", "second", "new"), db.songPlaylistMapTable.allSongsOf(row.id).first().map(Song::id))
    }

    @Test fun `editable source keeps unknown and local songs and only removes confirmed source departures`() = runBlocking {
        val row = saved(editable = true)
        Database.mapIgnore(row, media("legacy"), media("remote-keep"))

        assertTrue(refreshPlaylistSource(row) { listOf(media("remote-drop"), media("remote-keep")) })
        assertEquals(listOf("legacy", "remote-keep", "remote-drop"), ids(row))

        Database.mapIgnore(row, media("local-addition"))
        db.songPlaylistMapTable.updatePosition(row.id, "local-addition", -1)
        assertFalse(refreshPlaylistSource(row) { null })
        assertFalse(refreshPlaylistSource(row) { emptyList() })
        assertFalse(refreshPlaylistSource(row) { listOf(media("remote-keep"), media("")) })
        assertEquals(listOf("local-addition", "legacy", "remote-keep", "remote-drop"), ids(row))

        assertTrue(refreshPlaylistSource(row) { listOf(media("new-remote"), media("remote-keep"), media("new-remote")) })
        assertEquals(listOf("local-addition", "legacy", "remote-keep", "new-remote"), ids(row))

        Database.mapIgnore(row, media("remote-drop"))
        assertTrue(refreshPlaylistSource(row) { listOf(media("new-remote"), media("remote-keep")) })
        assertEquals(listOf("local-addition", "legacy", "remote-keep", "new-remote", "remote-drop"), ids(row))
    }

    @Test fun `editable source includes local edits made while fetching`() = runBlocking {
        val row = saved(editable = true)
        assertTrue(refreshPlaylistSource(row) { listOf(media("remote-keep"), media("remote-drop")) })

        assertTrue(refreshPlaylistSource(row) {
            Database.mapIgnore(row, media("concurrent-local"))
            db.songPlaylistMapTable.updatePosition(row.id, "concurrent-local", -1)
            listOf(media("remote-add"), media("remote-keep"))
        })
        assertEquals(listOf("concurrent-local", "remote-keep", "remote-add"), ids(row))
    }

    @Test fun `a track removed locally stays out while it is still in the source`() = runBlocking {
        val row = saved(editable = true)
        assertTrue(refreshPlaylistSource(row) { listOf(media("a"), media("b")) })
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        assertEquals(PlaylistRemovalResult(1, 0), removeStoredPlaylistSongs(row, listOf("a"), owner))

        assertTrue(refreshPlaylistSource(row) { listOf(media("a"), media("b"), media("c")) })
        assertEquals(listOf("b", "c"), ids(row))
        assertTrue(refreshPlaylistSource(row) { listOf(media("b"), media("c")) })
        assertTrue(refreshPlaylistSource(row) { listOf(media("b"), media("c"), media("a")) })
        assertEquals(listOf("b", "c", "a"), ids(row))
    }

    @Test fun `cancelling the caller during publication keeps membership and provenance paired`() = runBlocking {
        val row = saved(editable = true)
        assertTrue(refreshPlaylistSource(row) { listOf(media("a"), media("b")) })
        val refreshed = async {
            var checks = 0
            refreshPlaylistSource(row, refreshAllowed = {
                if (++checks == 3) cancel()
                true
            }) { listOf(media("b"), media("c")) }
        }
        refreshed.join()

        assertTrue(refreshed.isCancelled)
        assertEquals(listOf("b", "c"), ids(row))
        db.songPlaylistMapTable.deleteBySongId("c", row.id)
        assertTrue(refreshPlaylistSource(row) { listOf(media("b"), media("c")) })
        assertEquals(listOf("b"), ids(row))
    }

    @Test fun `source follows section pagination and rejects conflicting first-page tokens`() = runBlocking {
        val firstSong = mockk<Innertube.SongItem>()
        val nextSong = mockk<Innertube.SongItem>()
        val page = PlaylistPage(mockk(), null, listOf(firstSong), null, "section-token")

        val songs = collectPlaylistSourcePages(page) { token ->
            assertEquals("section-token", token)
            PlaylistContinuationPage(songs = listOf(nextSong), continuation = null)
        }
        assertEquals(listOf(firstSong, nextSong), songs)
        assertNull(collectPlaylistSourcePages(page.copy(songsContinuation = "different-token")) {
            error("A conflicting page must never be published")
        })
        assertNull(collectPlaylistSourcePages(page) { null })
    }

    @Test fun `relink clears old provenance and the same database retains new provenance across generation changes`() = runBlocking {
        mockkStatic(::profileStorageIdentity)
        var owner = ProfileStorageIdentity("default", "initial-generation")
        every { profileStorageIdentity(context, "default") } answers { owner }
        val row = saved(editable = true)
        assertTrue(refreshPlaylistSource(row) { listOf(media("old-source-item")) })

        val relinked = row.copy(browseId = "PLotherSource")
        db.playlistTable.update(relinked)
        assertTrue(refreshPlaylistSource(relinked) { listOf(media("new-source-item")) })
        assertEquals(listOf("old-source-item", "new-source-item"), ids(relinked))

        owner = owner.copy(generation = "replacement-generation")
        assertTrue(refreshPlaylistSource(relinked) { listOf(media("replacement")) })
        assertEquals(listOf("old-source-item", "replacement"), ids(relinked))
    }

    @Test fun `explicit relink invalidates provenance even when switching straight back to the first source`() = runBlocking {
        val row = saved(editable = true)
        val originalSource = listOf(media("old-source-item"))
        assertTrue(refreshPlaylistSource(row) { originalSource })

        assertTrue(changeStoredPlaylistBrowseId(row.id, "PLotherSource"))
        assertTrue(changeStoredPlaylistBrowseId(row.id, row.browseId))
        Database.transaction {
            seedImportedPlaylistSource(row, listOf(Song(
                id = "old-source-item", title = "old-source-item", durationText = null, thumbnailUrl = null,
            )))
        }

        assertTrue(refreshPlaylistSource(row) { listOf(media("new-source-item")) })
        assertEquals(listOf("old-source-item", "new-source-item"), ids(row))
    }

    @Test fun `initial source of a new import enables removals without claiming concurrent additions`() = runBlocking {
        val row = saved(editable = true)
        val imported = Song(id = "imported", title = "Imported", durationText = null, thumbnailUrl = null)
        Database.mapIgnore(row, imported)
        Database.mapIgnore(row, media("local-addition"))
        Database.transaction { seedImportedPlaylistSource(row, listOf(imported)) }

        assertTrue(refreshPlaylistSource(row) { listOf(media("remote-addition")) })
        assertEquals(listOf("local-addition", "remote-addition"), ids(row))
    }

    @Test fun `starting YouTube playlist push preserves the current local order and older local additions`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        val row = saved(editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        Database.mapIgnore(row, media("local"), media("remote-keep"))

        assertTrue(refreshPlaylistSource(row) { listOf(media("remote-new"), media("remote-keep")) })
        assertEquals(listOf("local", "remote-keep", "remote-new"), ids(row))
    }

    @Test fun `account sync stages the mirror and never adopts either local copy of the same source`() = runBlocking {
        val first = saved("PLsource", editable = true)
        val second = saved("VLPLsource", editable = true)
        val legacyBookmark = saved("VLPLsource", editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(legacyBookmark)
        Database.mapIgnore(legacyBookmark, media("legacy-bookmark"))
        Database.mapIgnore(first, media("first"))
        Database.mapIgnore(second, media("second"))
        val owner = requireNotNull(ProfileWorkOwner.capture(context))

        val incomplete = remotePage(remoteSong("partial"), continuation = "next")
        assertFalse(refreshYouTubePlaylistMirror(context, owner, "VLPLsource", "account", load = { incomplete }) { row, _ ->
            row.copy(name = "Remote", isEditable = true)
        })
        assertEquals(setOf(first.id, second.id, legacyBookmark.id), db.playlistTable.getAll().map(Playlist::id).toSet())
        assertEquals(listOf("first"), ids(first))
        assertEquals(listOf("second"), ids(second))

        val complete = remotePage(remoteSong("published", "occurrence"))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "VLPLsource", "account", load = { complete }) { row, _ ->
            row.copy(name = "Remote", isEditable = true)
        })
        val mirror = requireNotNull(db.playlistSourceStateTable.findMirror("account", "PLsource"))
        assertEquals(listOf("published"), ids(mirror))
        assertEquals("occurrence", db.songPlaylistMapTable.findById("published", mirror.id).first()?.setVideoId)
        assertEquals(listOf("first"), ids(first))
        assertEquals(listOf("second"), ids(second))
        assertEquals(listOf("legacy-bookmark"), ids(legacyBookmark))
        assertNull(db.playlistSourceStateTable.find(legacyBookmark.id))
    }

    @Test fun `automatic library sync discovers new mirrors and respects their switch before and after loading`() = runBlocking {
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        suspend fun sync(automatic: Boolean, load: suspend () -> PlaylistPage) = syncYouTubePlaylistMirror(
            context, owner, "VLPLsource", "account", load = { load() }, automatic = automatic,
        ) { row, _ -> row.copy(name = "Mirror", isEditable = true) }

        assertEquals(PlaylistMirrorSyncResult.Refreshed, sync(automatic = true) { remotePage(remoteSong("first")) })
        val mirror = requireNotNull(db.playlistSourceStateTable.findMirror("account", "PLsource"))
        assertFalse(mirror.isAutoSync)
        assertEquals(PlaylistMirrorSyncResult.Skipped, sync(automatic = true) { error("Mirror should not be loaded") })
        assertEquals(listOf("first"), ids(mirror))

        assertEquals(PlaylistMirrorSyncResult.Refreshed, sync(automatic = false) { remotePage(remoteSong("manual")) })
        assertEquals(listOf("manual"), ids(mirror))

        db.playlistTable.toggleAutoSync(mirror.id)
        assertEquals(PlaylistMirrorSyncResult.Refreshed, sync(automatic = true) { remotePage(remoteSong("enabled")) })
        assertEquals(listOf("enabled"), ids(mirror))

        assertEquals(PlaylistMirrorSyncResult.Skipped, sync(automatic = true) {
            db.playlistTable.toggleAutoSync(mirror.id)
            remotePage(remoteSong("disabled-during-load"))
        })
        assertEquals(listOf("enabled"), ids(mirror))
        assertFalse(requireNotNull(db.playlistSourceStateTable.findMirror("account", "PLsource")).isAutoSync)
    }

    @Test fun `verified mirror survives bookmark changes and reserves its original identity during relink`() = runBlocking {
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        suspend fun sync(accountKey: String, songId: String) = refreshYouTubePlaylistMirror(
            context, owner, "VLPLsource", accountKey, load = { remotePage(remoteSong(songId)) },
        ) { row, _ -> row.copy(name = "Mirror", isEditable = true) }

        assertTrue(sync("first-account", "before-bookmark"))
        val mirror = requireNotNull(db.playlistSourceStateTable.findMirror("first-account", "PLsource"))
        db.playlistTable.update(mirror.copy(isYoutubePlaylist = false))
        assertTrue(sync("first-account", "after-bookmark"))
        val unbookmarked = requireNotNull(db.playlistSourceStateTable.findMirror("first-account", "PLsource"))
        assertEquals(mirror.id, unbookmarked.id)
        assertFalse(unbookmarked.isYoutubePlaylist)
        assertEquals(listOf("after-bookmark"), ids(unbookmarked))

        assertTrue(changeStoredPlaylistBrowseId(mirror.id, "PLother"))
        assertTrue(sync("first-account", "unwanted"))
        assertEquals(listOf("after-bookmark"), ids(unbookmarked))
        assertEquals(mirror.id, db.playlistSourceStateTable.findMirror("first-account", "PLsource")?.id)
        assertTrue(sync("second-account", "other-account-song"))
        val otherMirror = requireNotNull(db.playlistSourceStateTable.findMirror("second-account", "PLsource"))
        assertEquals(listOf("other-account-song"), ids(otherMirror))
        assertEquals(2, db.playlistTable.getAll().size)

        assertTrue(changeStoredPlaylistBrowseId(mirror.id, "VLPLsource"))
        assertTrue(sync("first-account", "resumed"))
        assertEquals(listOf("after-bookmark", "resumed"), ids(unbookmarked))
    }

    @Test fun `online bookmark retains the active mirror and leaves another account and legacy copies intact`() = runBlocking {
        val firstSession = YouTubeSession("SAPISID=first", null, "first-account", "0")
        val secondSession = YouTubeSession("SAPISID=second", null, "second-account", "0")
        val firstAccount = requireNotNull(verifiedPlaylistMirrorAccountKey(firstSession))
        val secondAccount = requireNotNull(verifiedPlaylistMirrorAccountKey(secondSession))
        mockkObject(Innertube)
        var active = firstSession
        every { Innertube.youtubeSessionSnapshot() } answers { active }
        val foreign = saved("VLPLsource").copy(isYoutubePlaylist = true)
        val owned = saved("PLsource").copy(isYoutubePlaylist = true)
        val copy = saved("VLPLsource", editable = true).copy(isYoutubePlaylist = true)
        val unrelatedMirror = saved("VLPLsource").copy(isYoutubePlaylist = true)
        db.playlistTable.update(foreign)
        db.playlistTable.update(owned)
        db.playlistTable.update(copy)
        db.playlistTable.update(unrelatedMirror)
        Database.transaction {
            bindCreatedYouTubePlaylistMirror(foreign, secondAccount)
            bindCreatedYouTubePlaylistMirror(owned, firstAccount)
            bindCreatedYouTubePlaylistMirror(unrelatedMirror.copy(browseId = "VLPLother"), firstAccount)
        }
        Database.mapIgnore(foreign, media("foreign"))
        Database.mapIgnore(owned, media("owned"))
        Database.mapIgnore(copy, media("legacy"))
        Database.mapIgnore(unrelatedMirror, media("relinked"))

        val request = requireNotNull(PlaylistBookmarkRequest.capture(context))
        val candidates = db.playlistTable.findMusicBookmarkRows("VLPLsource", firstAccount).first()
        assertEquals(listOf(owned.id, copy.id), candidates.map { it.playlist.id })
        val draft = Playlist(name = "Source", browseId = "VLPLsource")
        assertEquals(owned.copy(isYoutubePlaylist = false), toggleOnlinePlaylistBookmark(request, draft, true)?.playlist)
        assertNull(db.playlistTable.findMusicBookmarkByBrowseId("VLPLsource", firstAccount).first())
        assertEquals(owned, toggleOnlinePlaylistBookmark(request, draft, false)?.playlist)

        active = secondSession
        assertNull(toggleOnlinePlaylistBookmark(request, draft, true))
        assertEquals(foreign, db.playlistTable.findMusicBookmarkByBrowseId("VLPLsource", secondAccount).first())
        assertEquals(copy, db.playlistTable.findById(copy.id).first())
        assertEquals(unrelatedMirror, db.playlistTable.findById(unrelatedMirror.id).first())
        assertEquals(listOf("foreign"), ids(foreign))
        assertEquals(listOf("owned"), ids(owned))
        assertEquals(listOf("legacy"), ids(copy))
        assertEquals(listOf("relinked"), ids(unrelatedMirror))
        assertEquals(4, db.playlistTable.getAll().size)
    }

    @Test fun `unbookmark and rebookmark reuse a legacy read only row without claiming it`() = runBlocking {
        val row = saved().copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        Database.mapIgnore(row, media("original"))
        val request = requireNotNull(PlaylistBookmarkRequest.capture(context))
        val draft = Playlist(name = "Source", browseId = "VLPLsource")

        assertEquals(row.copy(isYoutubePlaylist = false), toggleOnlinePlaylistBookmark(request, draft, true)?.playlist)
        assertNull(db.playlistTable.findMusicBookmarkByBrowseId("PLsource").first())
        assertEquals(row, toggleOnlinePlaylistBookmark(request, draft, false)?.playlist)
        assertEquals(listOf(row), db.playlistTable.getAll())
        assertEquals(listOf("original"), ids(row))
        assertNull(db.playlistSourceStateTable.find(row.id))
    }

    @Test
    // The synchronous JUnit entry waits for the bookmark transaction.
    fun `a bookmark of loaded tracks saves the membership in source order`() = runBlocking {
        val request = requireNotNull(PlaylistBookmarkRequest.capture(context))
        val draft = Playlist(name = "Source", browseId = "VLPLnewsource")
        val bookmark = requireNotNull(toggleOnlinePlaylistBookmark(
            request, draft, wasBookmarked = false,
            completeTracks = listOf(media("second"), media("first")),
        ))

        assertEquals(listOf("second", "first"), ids(bookmark.playlist))
    }

    @Test fun `matching legacy provenance is imported once and foreign legacy provenance is ignored`() = runBlocking {
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        val matched = saved(editable = true)
        val mismatched = saved(editable = true)
        for (playlist in listOf(matched, mismatched)) {
            Database.mapIgnore(playlist, media("former-source"), media("local-kept"))
            val identity = if (playlist == matched) "${owner.generation}:memory" else "other:memory"
            context.filesDir.resolve("profiles/${owner.id}/playlist-source-snapshots/${playlist.id}.json").apply {
                parentFile?.mkdirs()
                writeText("""
                    {"identity":"$identity","browseId":"PLsource",
                    "songIds":["former-source","locally-removed"],"localRemovals":["locally-removed"],"tracked":true}
                """.trimIndent())
            }
        }

        assertTrue(refreshPlaylistSource(matched) { listOf(media("locally-removed")) })
        assertEquals(listOf("local-kept"), ids(matched))
        assertTrue(refreshPlaylistSource(mismatched) { listOf(media("locally-removed")) })
        assertEquals(listOf("former-source", "local-kept", "locally-removed"), ids(mismatched))
        val state = requireNotNull(db.playlistSourceStateTable.find(matched.id))
        assertEquals(setOf("locally-removed"), state.snapshot().localRemovals)
        assertNull(state.mirrorAccountKey)

        assertTrue(refreshPlaylistSource(matched) { listOf(media("next")) })
        assertTrue(refreshPlaylistSource(matched) { listOf(media("locally-removed")) })
        assertEquals(listOf("local-kept", "locally-removed"), ids(matched))
    }

    @Test fun `a failed provenance write rolls back source membership`() = runBlocking {
        val playlist = saved(editable = true)
        Database.mapIgnore(playlist, media("original"))
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_provenance BEFORE INSERT ON PlaylistSourceState
            BEGIN SELECT RAISE(ABORT, 'Test failed provenance write'); END
        """.trimIndent())

        assertTrue(runCatching { refreshPlaylistSource(playlist) { listOf(media("new")) } }.isFailure)
        assertEquals(listOf("original"), ids(playlist))
        assertNull(db.playlistSourceStateTable.find(playlist.id))
    }

    @Test fun `an import waits behind refresh and persists its local provenance after push is enabled`() = runBlocking {
        val row = saved(editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        val remoteStarted = CompletableDeferred<Unit>()
        val finishRefresh = CompletableDeferred<Unit>()
        val refresh = async {
            refreshPlaylistSource(row) {
                remoteStarted.complete(Unit)
                finishRefresh.await()
                listOf(media("initial"))
            }
        }
        remoteStarted.await()
        val imported = Song(id = "local-edit", title = "Local edit", thumbnailUrl = null, durationText = null)
        val pendingImport = async { importSongsToPlaylist(row, listOf(imported)) }
        val overlapped = try {
            withTimeoutOrNull(300) { pendingImport.await() } != null
        } finally {
            finishRefresh.complete(Unit)
        }
        assertFalse(overlapped)
        assertTrue(refresh.await())
        assertTrue(pendingImport.await())
        assertTrue(refreshPlaylistSource(row) { listOf(media("local-edit"), media("initial")) })

        every { isYouTubeSyncEnabled() } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        assertTrue(refreshPlaylistSource(row) { listOf(media("initial")) })
        assertEquals(listOf("initial", "local-edit"), ids(row))
    }

    @Test fun `only the exact confirmed removal is applied and a stale refresh cannot reinsert it`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        mockkStatic(::isNetworkConnected)
        every { isNetworkConnected(context) } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        val row = saved(editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        val page = remotePage(
            remoteSong("first", "first-exact"), remoteSong("first", "first-other"),
            remoteSong("second", "second-first"), remoteSong("second", "second-other"),
        )
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = {
            remotePage(remoteSong("first", "first-exact"), remoteSong("second"))
        }) { current, _ -> current })
        mockkObject(YtMusic)
        coEvery { YtMusic.getPlaylist("PLsource") } returns Result.success(page)
        coEvery { YtMusic.removePlaylistOccurrence("PLsource", "first", "first-exact") } returns Result.success(Unit)

        val result = removeStoredPlaylistSongs(row, listOf("first", "second"), owner)
        assertEquals(PlaylistRemovalResult(1, 1), result)
        coVerify(exactly = 1) { YtMusic.removePlaylistOccurrence(any(), any(), any()) }
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = { page }) { current, _ -> current })
        assertEquals(listOf("second"), ids(row))
        val updated = remotePage(remoteSong("first", "first-other"), remoteSong("second", "second-first"))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = { updated }) { current, _ -> current })
        assertEquals(listOf("second", "first"), ids(row))
        assertEquals("first-other", db.songPlaylistMapTable.findById("first", row.id).first()?.setVideoId)
    }

    @Test fun `relink and reset invalidate only the changed playlists source occurrences`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        mockkStatic(::isNetworkConnected)
        every { isNetworkConnected(context) } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        val row = saved(editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        val other = saved("PLother", editable = true)
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        val originalPage = remotePage(remoteSong("track", "original-occurrence"))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row,
            load = { originalPage }) { current, _ -> current })
        db.songPlaylistMapTable.mapAtPosition("track", other.id, 7, "other-occurrence")

        assertTrue(changeStoredPlaylistBrowseId(row.id, "PLreplacement"))
        val relinked = requireNotNull(db.playlistTable.findById(row.id).first())
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLreplacement", "account", requested = relinked,
            load = { remotePage(remoteSong("track", "replacement-occurrence")) }) { current, _ -> current })
        val relinkedMapping = requireNotNull(db.songPlaylistMapTable.findById("track", row.id).first())
        assertEquals("replacement-occurrence", relinkedMapping.setVideoId)

        assertTrue(changeStoredPlaylistBrowseId(row.id, row.browseId))
        assertEquals(relinkedMapping.copy(setVideoId = null), db.songPlaylistMapTable.findById("track", row.id).first())
        assertEquals("other-occurrence", db.songPlaylistMapTable.findById("track", other.id).first()?.setVideoId)

        mockkObject(YtMusic)
        coEvery { YtMusic.getPlaylist("PLsource") } returns Result.success(originalPage)
        coEvery { YtMusic.removePlaylistOccurrence("PLsource", "track", "original-occurrence") } returns Result.success(Unit)
        assertEquals(PlaylistRemovalResult(1, 0), removeStoredPlaylistSongs(row, listOf("track"), owner))
        coVerify(exactly = 1) { YtMusic.removePlaylistOccurrence("PLsource", "track", "original-occurrence") }
    }

    @Test fun `an inherited stale occurrence fails safely until the source is refreshed`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        mockkStatic(::isNetworkConnected)
        every { isNetworkConnected(context) } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        val row = saved(editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row,
            load = { remotePage(remoteSong("track", "stale-occurrence")) }) { current, _ -> current })
        val currentPage = remotePage(remoteSong("track", "current-occurrence"))
        mockkObject(YtMusic)
        coEvery { YtMusic.getPlaylist("PLsource") } returns Result.success(currentPage)

        assertEquals(PlaylistRemovalResult(0, 1), removeStoredPlaylistSongs(row, listOf("track"), owner))
        assertEquals(listOf("track"), ids(row))
        coVerify(exactly = 0) { YtMusic.removePlaylistOccurrence(any(), any(), any()) }

        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row,
            load = { currentPage }) { current, _ -> current })
        coEvery { YtMusic.removePlaylistOccurrence("PLsource", "track", "current-occurrence") } returns Result.success(Unit)
        assertEquals(PlaylistRemovalResult(1, 0), removeStoredPlaylistSongs(row, listOf("track"), owner))
        coVerify(exactly = 1) { YtMusic.removePlaylistOccurrence("PLsource", "track", "current-occurrence") }
    }

    @Test fun `only a verified empty source may remove the last remote song`() = runBlocking {
        val row = saved(editable = false).copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = {
            remotePage(remoteSong("first", "occurrence"))
        }) { current, _ -> current })
        assertFalse(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = { remotePage() }) { current, _ -> current })
        assertEquals(listOf("first"), ids(row))

        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = {
            remotePage().copy(explicitlyEmpty = true)
        }) { current, _ -> current })
        assertTrue(ids(row).isEmpty())
    }

    @Test fun `a linked local copy is protected when push is enabled for YouTube playlists`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        val row = saved(editable = true)
        Database.mapIgnore(row, media("local"), media("remote-keep"))

        assertTrue(refreshPlaylistSource(row) { listOf(media("remote-new"), media("remote-keep")) })
        assertEquals(listOf("local", "remote-keep", "remote-new"), ids(row))
    }

    @Test fun `concurrent refreshes fetch and publish a playlist in request order`() = runBlocking {
        val row = saved()
        val firstFetchStarted = CompletableDeferred<Unit>()
        val finishFirstFetch = CompletableDeferred<Unit>()
        val secondFetchStarted = CompletableDeferred<Unit>()
        val first = async {
            refreshPlaylistSource(row) {
                firstFetchStarted.complete(Unit)
                finishFirstFetch.await()
                listOf(media("first"))
            }
        }
        firstFetchStarted.await()
        val second = async {
            refreshPlaylistSource(row) {
                secondFetchStarted.complete(Unit)
                listOf(media("second"))
            }
        }
        val overlappingFetch = try {
            withTimeoutOrNull(300) { secondFetchStarted.await() } != null
        } finally {
            finishFirstFetch.complete(Unit)
        }

        assertFalse(overlappingFetch)
        assertTrue(first.await())
        assertTrue(second.await())
        assertEquals(listOf("second"), ids(row))
    }

    @Test fun `null empty and failed source preserve snapshot and source race refuses replacement`() = runBlocking {
        val row = saved("MPSPopaque")
        Database.mapIgnore(row, media("old"))
        assertFalse(refreshPlaylistSource(row) { null })
        assertFalse(refreshPlaylistSource(row) { emptyList() })
        try {
            refreshPlaylistSource(row) { error("network failed") }
        } catch (_: IllegalStateException) { }
        assertEquals(listOf("old"), ids(row))
        assertFalse(refreshPlaylistSource(row) { exactId ->
            assertEquals("MPSPopaque", exactId)
            db.playlistTable.update(row.copy(browseId = "MPSPchanged"))
            listOf(media("new"))
        })
        assertEquals(listOf("old"), ids(row))
    }

    @Test fun `stored membership guard rejects stale editable target while direct order remains mutable`() = runBlocking<Unit> {
        val editable = saved(editable = true)
        db.playlistTable.update(editable.copy(isEditable = false))
        assertFalse(canEditStoredPlaylistMembership(editable.id))
        var rejected = false
        try {
            importSongsToPlaylist(editable, listOf(Song(id = "blocked", title = "Blocked", durationText = null, thumbnailUrl = null)))
        } catch (_: IllegalStateException) { rejected = true }
        assertTrue(rejected)
        assertTrue(ids(editable).isEmpty())
        Database.mapIgnore(editable, media("a"), media("b"))
        assertFalse(editStoredPlaylistMembership(editable.id) {
            songPlaylistMapTable.deleteBySongId("a", editable.id)
            songPlaylistMapTable.map("blocked", editable.id)
        })
        assertEquals(listOf("a", "b"), ids(editable))
        db.songPlaylistMapTable.updatePosition(editable.id, "b", -1)
        assertEquals(listOf("b", "a"), ids(editable))
    }

    @Test fun `preference defaults and overrides are per playlist and independent of account sync`() {
        val readonly = saved()
        val editable = saved("PLeditable", editable = true)
        val prefs = PlaylistRefreshPreferences(context)
        assertTrue(prefs.get(readonly))
        assertFalse(prefs.get(editable))
        prefs.set(readonly.id, false)
        prefs.set(editable.id, true)
        assertFalse(prefs.get(readonly))
        assertTrue(prefs.get(editable))
        assertFalse(readonly.isAutoSync)
        assertFalse(editable.isAutoSync)
    }

    @Test fun `opening waits for row refreshes once and reopening respects persisted switch`() {
        val row = saved()
        val loaded = mutableStateOf<Playlist?>(null)
        val visible = mutableStateOf(true)
        var requests = 0
        compose.setContent {
            if (visible.value) RefreshPlaylistOnOpening(row.id, loaded.value, offline = false) { requests++ }
        }
        compose.runOnIdle { assertEquals(0, requests); loaded.value = row }
        compose.runOnIdle { assertEquals(1, requests); loaded.value = row.copy(name = "Changed") }
        compose.runOnIdle { assertEquals(1, requests); PlaylistRefreshPreferences(context).set(row.id, false) }
        compose.runOnIdle { assertEquals(1, requests); visible.value = false }
        compose.runOnIdle { visible.value = true }
        compose.runOnIdle { assertEquals(1, requests); visible.value = false }
        compose.runOnIdle { PlaylistRefreshPreferences(context).set(row.id, true); visible.value = true }
        compose.runOnIdle { assertEquals(2, requests) }
    }

    @Test fun `manual refresh toolbar leaves completion feedback to the source refresh`() {
        mockkObject(Toaster)
        every { Toaster.done() } just Runs
        var refreshes = 0
        lateinit var refresh: MenuIcon
        compose.setContent { refresh = Synchronize { refreshes++ } }

        compose.runOnIdle {
            refresh.onShortClick()
            assertEquals(1, refreshes)
            verify(exactly = 0) { Toaster.done() }
        }
    }

    @Test fun `toolbar action reads live state and keeps the menu open`() {
        val row = saved()
        var action: PlaylistRefreshOnOpenAction? = null
        var retained: PlaylistRefreshOnOpenAction? = null
        var color: Color? = null
        var title: String? = null
        val menu = MenuState()
        val appearance = appearance()
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalMenuState provides menu) {
                action = playlistRefreshOnOpenAction(row)
                color = requireNotNull(action).color
                title = requireNotNull(action).menuIconTitle
            }
        }
        compose.runOnIdle {
            retained = action
            assertTrue(requireNotNull(action).enabled)
            assertEquals(R.drawable.sync_off, requireNotNull(action).iconId)
            assertEquals(appearance.colorPalette.accent, color)
            assertEquals(context.getString(R.string.playlist_refresh_on_open_disable), title)
            menu.display { }
            requireNotNull(action).onShortClick()
            assertTrue(menu.isDisplayed)
        }
        compose.runOnIdle {
            assertSame(retained, action)
            assertFalse(requireNotNull(retained).enabled)
            assertEquals(R.drawable.sync, requireNotNull(retained).iconId)
            assertEquals(appearance.colorPalette.text, color)
            assertEquals(context.getString(R.string.playlist_refresh_on_open_enable), title)
            assertFalse(PlaylistRefreshPreferences(context).get(row))
            requireNotNull(retained).onShortClick()
            requireNotNull(retained).onShortClick()
            assertFalse(requireNotNull(retained).enabled)
            assertFalse(PlaylistRefreshPreferences(context).get(row))
            assertFalse(context.preferences.getBoolean("playlist_refresh_on_open_999", false))
        }
        compose.runOnIdle { PlaylistRefreshPreferences(context).set(row.id, true) }
        compose.runOnIdle {
            assertSame(retained, action)
            assertTrue(requireNotNull(retained).enabled)
            assertEquals(R.drawable.sync_off, requireNotNull(retained).iconId)
            assertEquals(appearance.colorPalette.accent, color)
        }
    }


    @Test fun `no action swipe direction never invokes callback while opposite configured action works`() {
        var removed = 0
        var played = 0
        val appearance = appearance()
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                SwipeableContent(
                    swipeToLeftIcon = null,
                    swipeToRightIcon = R.drawable.play_skip_forward,
                    onSwipeToLeft = { removed++ },
                    onSwipeToRight = { played++ },
                    modifier = Modifier.testTag("swipe").size(300.dp, 64.dp),
                ) { Box(Modifier.size(300.dp, 64.dp)) }
            }
        }
        compose.onNodeWithTag("swipe").performTouchInput { swipeLeft() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(0, played) }
        compose.onNodeWithTag("swipe").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(1, played) }
        compose.onNodeWithTag("swipe").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(2, played) }
        compose.onNodeWithTag("swipe").performTouchInput {
            down(center)
            moveTo(center + Offset(10f, 0f))
            cancel()
        }
        compose.onNodeWithTag("swipe").performTouchInput { swipeUp() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(2, played) }
        compose.onNodeWithTag("swipe").performTouchInput { swipeRight() }
        compose.runOnIdle { assertEquals(0, removed); assertEquals(3, played) }
    }

    @Test fun `radio keeps live binder state exact start action and menu dismissal with the shared base`() {
        val binder = mockk<PlayerServiceModern.Binder>(relaxed = true)
        val active = mutableStateOf(false)
        every { binder.isRadioActive } answers { active.value }
        every { binder.startRadio(any<MediaItem>(), false, null, true) } answers { active.value = true }
        every { binder.stopRadio(showToast = true) } answers { active.value = false }
        every { binder.radioActionTextRes } answers {
            if (active.value) R.string.radio_action_stop else R.string.radio_action_start
        }
        val song = Song(id = "radio-song", title = "Radio song", durationText = null, thumbnailUrl = null)
        val menu = MenuState()
        var radio: Radio? = null
        var color: Color? = null
        var title: String? = null
        val appearance = appearance()
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalMenuState provides menu,
                LocalPlayerServiceBinder provides binder,
            ) {
                radio = Radio { listOf(song) }
                color = requireNotNull(radio).color
                title = requireNotNull(radio).menuIconTitle
            }
        }
        compose.runOnIdle {
            assertEquals(R.drawable.radio, requireNotNull(radio).iconId)
            assertEquals(appearance.colorPalette.text, color)
            assertEquals(context.getString(R.string.radio_action_start), title)
            menu.display { }
            requireNotNull(radio).onShortClick()
            assertFalse(menu.isDisplayed)
            verify(exactly = 1) {
                binder.startRadio(match<MediaItem> { it.mediaId == song.id }, false, null, true)
            }
            every { binder.player.currentMediaItem } returns null
        }
        compose.runOnIdle {
            assertEquals(R.drawable.radio_stop, requireNotNull(radio).iconId)
            assertEquals(appearance.colorPalette.accent, color)
            assertEquals(context.getString(R.string.radio_action_stop), title)
            menu.display { }
            requireNotNull(radio).onShortClick()
            assertFalse(menu.isDisplayed)
            verify(exactly = 1) { binder.stopRadio(showToast = true) }
        }
    }

    private fun appearance(): Appearance {
        val shape = RoundedCornerShape(20.dp)
        return Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape,
            uiRoundnessShape = shape,
            artistThumbnailShape = shape,
        )
    }

}
