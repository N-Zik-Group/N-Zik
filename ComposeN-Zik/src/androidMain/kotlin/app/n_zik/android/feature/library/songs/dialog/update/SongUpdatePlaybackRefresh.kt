package app.n_zik.android.feature.library.songs.dialog.update

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.PlaybackTrackRow
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.automotive.models.mapping.SessionMediaItemMapper
import app.n_zik.android.playback.services.metadata.withCurrentTrackIdentity
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks
import app.n_zik.android.playback.services.session.sessionArtistTrackId
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.committedExplicitMarker
import app.n_zik.android.playback.services.streaming.provisionalExplicitMarker
import app.n_zik.android.playback.services.streaming.setProvisionalExplicitMarker
import app.n_zik.android.playback.services.streaming.setStoredModifiedTitleMarker
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.preferences

/** Updates player/menu snapshots only after the corresponding database commit. */
@UnstableApi
internal object SongUpdatePlaybackRefresh {
    suspend fun publish(
        binder: PlayerServiceModern.Binder?,
        song: Song,
        selection: SongUpdateSelection,
        profile: String,
    ) {
        if (binder == null || !selection.needsFetch) return
        val context = appContext()
        if (getActiveProfile(context) != profile || Database.FILE_NAME != Database.fileNameForProfile(profile)) return
        val songTable = Database.songTable
        val preferences = context.preferences
        val identity = withContext(NzikDispatchers.DATA) { songTable.observePlaybackTracks(listOf(song.id)).first().singleOrNull() }
        withContext(NzikDispatchers.UI) {
            if (getActiveProfile(context) != profile) return@withContext
            refresh(binder.player, song, selection, identity) {
                preferences.getString("old_browse_id_$it", null)
            }
        }
    }

    internal fun refresh(
        player: Player,
        song: Song,
        selection: SongUpdateSelection,
        identity: PlaybackTrackRow? = null,
        originalId: (String) -> String? = { null },
    ) {
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            if (item.mediaId != song.id && item.sessionArtistTrackId() != song.id) continue
            val extras = Bundle(item.mediaMetadata.extras ?: Bundle())
            val metadata = item.mediaMetadata.buildUpon()
            if (selection.title) {
                extras.remove(SessionMetadataFallbacks.LOCAL_TITLE_FALLBACK_EXTRA)
                metadata.setTitle(cleanPrefix(song.title))
                extras.putBoolean("isTitleModified", song.title.startsWith(MODIFIED_PREFIX, true))
                extras.setStoredModifiedTitleMarker(song.title)
                val committed = song.title.committedExplicitMarker()
                val provisional = if (song.title.startsWith(MODIFIED_PREFIX, ignoreCase = true)) {
                    item.provisionalExplicitMarker()
                } else {
                    committed == CommittedExplicitMarker.Explicit
                }
                val explicit = when (committed) {
                    CommittedExplicitMarker.Explicit -> true
                    CommittedExplicitMarker.ManuallyCleared -> false
                    else -> provisional == true
                }
                extras.setProvisionalExplicitMarker(provisional)
                extras.putBoolean(EXPLICIT_BUNDLE_TAG, explicit)
                extras.putBoolean("androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT", explicit)
            }
            if (selection.authors) {
                extras.remove(SessionMetadataFallbacks.LOCAL_ARTIST_FALLBACK_EXTRA)
                metadata.setArtist(song.artistsText?.let(::cleanPrefix))
                extras.putBoolean("isArtistModified", song.artistsText?.startsWith(MODIFIED_PREFIX, true) == true)
            }
            if (selection.thumbnail) {
                val source = song.thumbnailUrl?.let(::cleanPrefix)
                metadata.setArtworkUri(source?.let(Uri::parse)).setArtworkData(null, null)
                extras.putString(SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA, source)
                extras.putBoolean("isCoverModified", song.thumbnailUrl?.startsWith(MODIFIED_PREFIX, true) == true)
            }
            val replacement = item.buildUpon().setMediaMetadata(metadata.setExtras(extras).build()).build()
            val updated = identity?.let { replacement.withCurrentTrackIdentity(it, originalId) } ?: replacement
            if (updated !== replacement || replacement != item) player.replaceMediaItem(index, updated)
        }
    }
}
