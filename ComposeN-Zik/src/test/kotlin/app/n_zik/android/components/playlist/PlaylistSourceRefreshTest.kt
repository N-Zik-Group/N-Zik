package app.n_zik.android.components.playlist

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

import android.app.Application
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.components.image.PosixAtomicFileShadow
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.canEditStoredPlaylistMembership
import app.n_zik.android.core.database.editStoredPlaylistMembership
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.PlaylistSongSortBy
import app.n_zik.android.intents.RewindPlaylistNotificationTarget
import app.n_zik.android.intents.resolveRewindPlaylistNotification
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.utils.SyncDetailCapture
import app.n_zik.android.utils.SyncStatusDetail
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.playlist.PlaylistRefreshPreferences
import app.n_zik.android.utils.playlist.importSongsToPlaylist
import app.n_zik.android.utils.playlistYouTubeAccount
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.publishIfPlaylistStillLocal
import app.n_zik.android.utils.pushYTMSavedEpisodes
import app.n_zik.android.utils.syncPushPlaylistKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YouTubeSession
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.PlaylistContinuationPage
import app.n_zik.innertube.requests.PlaylistPage

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, shadows = [PosixAtomicFileShadow::class])
// JUnit entrypoints synchronously bridge Room's suspend transaction API.
@androidx.media3.common.util.UnstableApi
class PlaylistSourceRefreshTest {

    private val playlistAccountMirrorScenarios by lazy {
        PlaylistAccountMirrorScenarios(fixture)
    }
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
    private val fixture = PlaylistSourceRefreshFixture()
    private val context get() = fixture.context
    private val db get() = fixture.db

    @Before fun setup() = fixture.setup()

    @After fun cleanup() = fixture.cleanup()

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
        mockkStatic(::playlistYouTubeAccount)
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
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media(video))
        assertTrue(push())
        assertEquals(SyncStatusDetail.PushResult(1, 0), detail.detail)

        db.playlistTable.update(row.copy(browseId = "SE"))
        coEvery { publisher.append("SE", video) } returns Result.failure(IllegalStateException("Edit rejected"))
        assertFalse(push())
        assertEquals(SyncStatusDetail.PushResult(0, 1), detail.detail)
        coVerify(exactly = 2) { publisher.append("SE", video) }
    }

    private fun saved(id: String = "PLsource", editable: Boolean = false): Playlist = fixture.saved(id, editable)

    private fun ids(playlist: Playlist) = fixture.readPlaylistIds(playlist)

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
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("b"), PlaylistSourceTrackFixtures.media("a"), PlaylistSourceTrackFixtures.media("removed"))
        Database.mapIgnore(other, PlaylistSourceTrackFixtures.media("removed"))
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("a"), PlaylistSourceTrackFixtures.media("new"), PlaylistSourceTrackFixtures.media("b")) })
        assertEquals(listOf("b", "a", "new"), ids(row))
        assertEquals(listOf("removed"), ids(other))
        assertEquals(row, db.playlistTable.getAll().first { it.id == row.id })
    }

    @Test fun `refresh keeps the original date added order for surviving tracks`() = runBlocking {
        val row = saved()
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("first"), PlaylistSourceTrackFixtures.media("second"), PlaylistSourceTrackFixtures.media("removed"))
        db.songPlaylistMapTable.updatePosition(row.id, "first", 2)
        db.songPlaylistMapTable.updatePosition(row.id, "second", 0)

        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("first"), PlaylistSourceTrackFixtures.media("new"), PlaylistSourceTrackFixtures.media("second")) })

        assertEquals(listOf("second", "first", "new"), ids(row))
        assertEquals(listOf("first", "second", "new"), db.songPlaylistMapTable.allSongsOf(row.id).first().map(Song::id))
    }

    @Test fun `editable source keeps unknown and local songs and only removes confirmed source departures`() = runBlocking {
        val row = saved(editable = true)
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("legacy"), PlaylistSourceTrackFixtures.media("remote-keep"))

        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("remote-drop"), PlaylistSourceTrackFixtures.media("remote-keep")) })
        assertEquals(listOf("legacy", "remote-keep", "remote-drop"), ids(row))

        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("local-addition"))
        db.songPlaylistMapTable.updatePosition(row.id, "local-addition", -1)
        assertFalse(refreshPlaylistSource(row) { null })
        assertFalse(refreshPlaylistSource(row) { emptyList() })
        assertFalse(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("remote-keep"), PlaylistSourceTrackFixtures.media("")) })
        assertEquals(listOf("local-addition", "legacy", "remote-keep", "remote-drop"), ids(row))

        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("new-remote"), PlaylistSourceTrackFixtures.media("remote-keep"), PlaylistSourceTrackFixtures.media("new-remote")) })
        assertEquals(listOf("local-addition", "legacy", "remote-keep", "new-remote"), ids(row))

        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("remote-drop"))
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("new-remote"), PlaylistSourceTrackFixtures.media("remote-keep")) })
        assertEquals(listOf("local-addition", "legacy", "remote-keep", "new-remote", "remote-drop"), ids(row))
    }

    @Test fun `editable source includes local edits made while fetching`() = runBlocking {
        val row = saved(editable = true)
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("remote-keep"), PlaylistSourceTrackFixtures.media("remote-drop")) })

        assertTrue(refreshPlaylistSource(row) {
            Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("concurrent-local"))
            db.songPlaylistMapTable.updatePosition(row.id, "concurrent-local", -1)
            listOf(PlaylistSourceTrackFixtures.media("remote-add"), PlaylistSourceTrackFixtures.media("remote-keep"))
        })
        assertEquals(listOf("concurrent-local", "remote-keep", "remote-add"), ids(row))
    }

    @Test fun `a track removed locally stays out while it is still in the source`() = runBlocking {
        val row = saved(editable = true)
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("a"), PlaylistSourceTrackFixtures.media("b")) })
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        assertEquals(PlaylistRemovalResult(1, 0), removeStoredPlaylistSongs(row, listOf("a"), owner))

        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("a"), PlaylistSourceTrackFixtures.media("b"), PlaylistSourceTrackFixtures.media("c")) })
        assertEquals(listOf("b", "c"), ids(row))
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("b"), PlaylistSourceTrackFixtures.media("c")) })
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("b"), PlaylistSourceTrackFixtures.media("c"), PlaylistSourceTrackFixtures.media("a")) })
        assertEquals(listOf("b", "c", "a"), ids(row))
    }

    @Test fun `cancelling the caller during publication keeps membership and provenance paired`() = runBlocking {
        val row = saved(editable = true)
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("a"), PlaylistSourceTrackFixtures.media("b")) })
        val refreshed = async {
            var checks = 0
            refreshPlaylistSource(row, refreshAllowed = {
                if (++checks == 3) cancel()
                true
            }) { listOf(PlaylistSourceTrackFixtures.media("b"), PlaylistSourceTrackFixtures.media("c")) }
        }
        refreshed.join()

        assertTrue(refreshed.isCancelled)
        assertEquals(listOf("b", "c"), ids(row))
        db.songPlaylistMapTable.deleteBySongId("c", row.id)
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("b"), PlaylistSourceTrackFixtures.media("c")) })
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
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("old-source-item")) })

        val relinked = row.copy(browseId = "PLotherSource")
        db.playlistTable.update(relinked)
        assertTrue(refreshPlaylistSource(relinked) { listOf(PlaylistSourceTrackFixtures.media("new-source-item")) })
        assertEquals(listOf("old-source-item", "new-source-item"), ids(relinked))

        owner = owner.copy(generation = "replacement-generation")
        assertTrue(refreshPlaylistSource(relinked) { listOf(PlaylistSourceTrackFixtures.media("replacement")) })
        assertEquals(listOf("old-source-item", "replacement"), ids(relinked))
    }

    @Test fun `explicit relink invalidates provenance even when switching straight back to the first source`() = runBlocking {
        val row = saved(editable = true)
        val originalSource = listOf(PlaylistSourceTrackFixtures.media("old-source-item"))
        assertTrue(refreshPlaylistSource(row) { originalSource })

        assertTrue(changeStoredPlaylistBrowseId(row.id, "PLotherSource"))
        assertTrue(changeStoredPlaylistBrowseId(row.id, row.browseId))
        Database.transaction {
            seedImportedPlaylistSource(row, listOf(Song(
                id = "old-source-item", title = "old-source-item", durationText = null, thumbnailUrl = null,
            )))
        }

        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("new-source-item")) })
        assertEquals(listOf("old-source-item", "new-source-item"), ids(row))
    }

    @Test fun `initial source of a new import enables removals without claiming concurrent additions`() = runBlocking {
        val row = saved(editable = true)
        val imported = Song(id = "imported", title = "Imported", durationText = null, thumbnailUrl = null)
        Database.mapIgnore(row, imported)
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("local-addition"))
        Database.transaction { seedImportedPlaylistSource(row, listOf(imported)) }

        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("remote-addition")) })
        assertEquals(listOf("local-addition", "remote-addition"), ids(row))
    }

    @Test fun `starting YouTube playlist push preserves the current local order and older local additions`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        val row = saved(editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("local"), PlaylistSourceTrackFixtures.media("remote-keep"))

        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("remote-new"), PlaylistSourceTrackFixtures.media("remote-keep")) })
        assertEquals(listOf("local", "remote-keep", "remote-new"), ids(row))
    }

    @Test fun `account sync stages the mirror and never adopts either local copy of the same source`() =
        playlistAccountMirrorScenarios.`account sync stages the mirror and never adopts either local copy of the same source`()

    @Test fun `automatic library sync discovers new mirrors and respects their switch before and after loading`() =
        playlistAccountMirrorScenarios.`automatic library sync discovers new mirrors and respects their switch before and after loading`()

    @Test fun `verified mirror survives bookmark changes and reserves its original identity during relink`() =
        playlistAccountMirrorScenarios.`verified mirror survives bookmark changes and reserves its original identity during relink`()

    @Test fun `online bookmark retains the active mirror and leaves another account and legacy copies intact`() =
        playlistAccountMirrorScenarios.`online bookmark retains the active mirror and leaves another account and legacy copies intact`()

    @Test fun `unbookmark and rebookmark reuse a legacy read only row without claiming it`() =
        playlistAccountMirrorScenarios.`unbookmark and rebookmark reuse a legacy read only row without claiming it`()

    @Test
    // The synchronous JUnit entry waits for the bookmark transaction.
    fun `a bookmark of loaded tracks saves the membership in source order`() =
        playlistAccountMirrorScenarios.`a bookmark of loaded tracks saves the membership in source order`()

    @Test fun `matching legacy provenance is imported once and foreign legacy provenance is ignored`() = runBlocking {
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        val matched = saved(editable = true)
        val mismatched = saved(editable = true)
        for (playlist in listOf(matched, mismatched)) {
            Database.mapIgnore(playlist, PlaylistSourceTrackFixtures.media("former-source"), PlaylistSourceTrackFixtures.media("local-kept"))
            val identity = if (playlist == matched) "${owner.generation}:memory" else "other:memory"
            context.filesDir.resolve("profiles/${owner.id}/playlist-source-snapshots/${playlist.id}.json").apply {
                parentFile?.mkdirs()
                writeText("""
                    {"identity":"$identity","browseId":"PLsource",
                    "songIds":["former-source","locally-removed"],"localRemovals":["locally-removed"],"tracked":true}
                """.trimIndent())
            }
        }

        assertTrue(refreshPlaylistSource(matched) { listOf(PlaylistSourceTrackFixtures.media("locally-removed")) })
        assertEquals(listOf("local-kept"), ids(matched))
        assertTrue(refreshPlaylistSource(mismatched) { listOf(PlaylistSourceTrackFixtures.media("locally-removed")) })
        assertEquals(listOf("former-source", "local-kept", "locally-removed"), ids(mismatched))
        val state = requireNotNull(db.playlistSourceStateTable.find(matched.id))
        assertEquals(setOf("locally-removed"), state.snapshot().localRemovals)
        assertNull(state.mirrorAccountKey)

        assertTrue(refreshPlaylistSource(matched) { listOf(PlaylistSourceTrackFixtures.media("next")) })
        assertTrue(refreshPlaylistSource(matched) { listOf(PlaylistSourceTrackFixtures.media("locally-removed")) })
        assertEquals(listOf("local-kept", "locally-removed"), ids(matched))
    }

    @Test fun `a failed provenance write rolls back source membership`() = runBlocking {
        val playlist = saved(editable = true)
        Database.mapIgnore(playlist, PlaylistSourceTrackFixtures.media("original"))
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER fail_provenance BEFORE INSERT ON PlaylistSourceState
            BEGIN SELECT RAISE(ABORT, 'Test failed provenance write'); END
        """.trimIndent())

        assertTrue(runCatching { refreshPlaylistSource(playlist) { listOf(PlaylistSourceTrackFixtures.media("new")) } }.isFailure)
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
                listOf(PlaylistSourceTrackFixtures.media("initial"))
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
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("local-edit"), PlaylistSourceTrackFixtures.media("initial")) })

        every { isYouTubeSyncEnabled() } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("initial")) })
        assertEquals(listOf("initial", "local-edit"), ids(row))
    }

    @Test fun `only the exact confirmed removal is applied and a stale refresh cannot reinsert it`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        mockkStatic(::isNetworkConnected)
        every { isNetworkConnected(context) } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        val row = saved(editable = true).copy(isYoutubePlaylist = true)
        db.playlistTable.update(row)
        val page = PlaylistSourceTrackFixtures.remotePage(
            PlaylistSourceTrackFixtures.remoteSong("first", "first-exact"), PlaylistSourceTrackFixtures.remoteSong("first", "first-other"),
            PlaylistSourceTrackFixtures.remoteSong("second", "second-first"), PlaylistSourceTrackFixtures.remoteSong("second", "second-other"),
        )
        val owner = requireNotNull(ProfileWorkOwner.capture(context))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = {
            PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("first", "first-exact"), PlaylistSourceTrackFixtures.remoteSong("second"))
        }) { current, _ -> current })
        mockkObject(YtMusic)
        coEvery { YtMusic.getPlaylist("PLsource") } returns Result.success(page)
        coEvery { YtMusic.removePlaylistOccurrence("PLsource", "first", "first-exact") } returns Result.success(Unit)

        val result = removeStoredPlaylistSongs(row, listOf("first", "second"), owner)
        assertEquals(PlaylistRemovalResult(1, 1), result)
        coVerify(exactly = 1) { YtMusic.removePlaylistOccurrence(any(), any(), any()) }
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = { page }) { current, _ -> current })
        assertEquals(listOf("second"), ids(row))
        val updated = PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("first", "first-other"), PlaylistSourceTrackFixtures.remoteSong("second", "second-first"))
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
        val originalPage = PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("track", "original-occurrence"))
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row,
            load = { originalPage }) { current, _ -> current })
        db.songPlaylistMapTable.mapAtPosition("track", other.id, 7, "other-occurrence")

        assertTrue(changeStoredPlaylistBrowseId(row.id, "PLreplacement"))
        val relinked = requireNotNull(db.playlistTable.findById(row.id).first())
        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLreplacement", "account", requested = relinked,
            load = { PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("track", "replacement-occurrence")) }) { current, _ -> current })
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
            load = { PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("track", "stale-occurrence")) }) { current, _ -> current })
        val currentPage = PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("track", "current-occurrence"))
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
            PlaylistSourceTrackFixtures.remotePage(PlaylistSourceTrackFixtures.remoteSong("first", "occurrence"))
        }) { current, _ -> current })
        assertFalse(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = { PlaylistSourceTrackFixtures.remotePage() }) { current, _ -> current })
        assertEquals(listOf("first"), ids(row))

        assertTrue(refreshYouTubePlaylistMirror(context, owner, "PLsource", "account", requested = row, load = {
            PlaylistSourceTrackFixtures.remotePage().copy(explicitlyEmpty = true)
        }) { current, _ -> current })
        assertTrue(ids(row).isEmpty())
    }

    @Test fun `a linked local copy is protected when push is enabled for YouTube playlists`() = runBlocking {
        every { isYouTubeSyncEnabled() } returns true
        context.preferences.edit().putBoolean(syncPushPlaylistKey, true).commit()
        val row = saved(editable = true)
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("local"), PlaylistSourceTrackFixtures.media("remote-keep"))

        assertTrue(refreshPlaylistSource(row) { listOf(PlaylistSourceTrackFixtures.media("remote-new"), PlaylistSourceTrackFixtures.media("remote-keep")) })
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
                listOf(PlaylistSourceTrackFixtures.media("first"))
            }
        }
        firstFetchStarted.await()
        val second = async {
            refreshPlaylistSource(row) {
                secondFetchStarted.complete(Unit)
                listOf(PlaylistSourceTrackFixtures.media("second"))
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
        Database.mapIgnore(row, PlaylistSourceTrackFixtures.media("old"))
        assertFalse(refreshPlaylistSource(row) { null })
        assertFalse(refreshPlaylistSource(row) { emptyList() })
        try {
            refreshPlaylistSource(row) { error("network failed") }
        } catch (_: IllegalStateException) { }
        assertEquals(listOf("old"), ids(row))
        assertFalse(refreshPlaylistSource(row) { exactId ->
            assertEquals("MPSPopaque", exactId)
            db.playlistTable.update(row.copy(browseId = "MPSPchanged"))
            listOf(PlaylistSourceTrackFixtures.media("new"))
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
        Database.mapIgnore(editable, PlaylistSourceTrackFixtures.media("a"), PlaylistSourceTrackFixtures.media("b"))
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
}
