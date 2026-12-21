package app.n_zik.android.feature.library.playlists.actions

import androidx.media3.common.util.UnstableApi
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.models.Song
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushPlaylistKey
import app.n_zik.android.utils.playlist.snapshot

@UnstableApi
// JUnit callers need synchronous completion of the Room transactions.
internal fun PlaylistSourceRefreshTest.importMatchingLegacyProvenance() = runBlocking {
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

@UnstableApi
internal fun PlaylistSourceRefreshTest.rollBackFailedProvenanceWrite() = runBlocking {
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

@UnstableApi
internal fun PlaylistSourceRefreshTest.serializeImportBehindRefresh() = runBlocking {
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
