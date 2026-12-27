package app.n_zik.android.feature.library.songs.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.Flow
import app.n_zik.android.R
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.artistLinksWithStoredFallback
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.database.mappings.trackBrowseIdOrigin
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.core.media.splitArtistNames
import app.n_zik.android.core.media.usableTrackArtistName
import app.n_zik.innertube.models.common.ArtistConjunctions

/** Observes metadata only while the row is composed and its lifecycle is active. */
@Composable
internal fun rememberSongDisplayMetadata(song: Song, storedSongs: Flow<Song?>): Song {
    val stored by storedSongs.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    return resolveSongDisplayMetadata(song, stored)
}

internal fun resolveSongDisplayMetadata(incoming: Song, stored: Song?): Song {
    if (stored == null || stored.id != incoming.id) return incoming
    // A reset's cleared artwork/artist fields are authoritative; only duration can be enriched remotely.
    return if (stored.durationText.isNullOrBlank() && !incoming.durationText.isNullOrBlank()) {
        stored.copy(durationText = incoming.durationText).apply { playCount = stored.playCount }
    } else {
        stored
    }
}

/** Keeps a row's stored byline and its exact artist identities in the same presentation. */
@Composable
internal fun songArtistDisplayLabel(
    song: Song,
    storedCredits: List<Info>,
    source: MediaItem? = null,
): String {
    val preferences = LocalContext.current.preferences
    val placeholder = stringResource(R.string.metadata_unknown_artist)
    val linked = (source?.artistLinksWithStoredFallback(storedCredits) {
        preferences.trackBrowseIdOrigin(song.id, it)
    } ?: storedCredits).filter { isArtistIdForSong(it.id, song.isLocal) && (!song.isLocal || localTrackTag(it.name) != null) }
    val artist = source?.mediaMetadata?.artist?.toString()
    val stored = song.artistsText
    val local = song.isLocal
    // Resolve profile edits above, then reuse the byline across artwork color frames.
    return remember(stored, local, artist, linked, placeholder, ArtistConjunctions.conjunctions) {
        val storedName = usableTrackArtistName(stored, placeholder, local)
        val sourceName = artist?.takeIf {
            usableTrackArtistName(it, placeholder, local).splitArtistNames().size > storedName.splitArtistNames().size
        }
        resolveTrackArtistName(sourceName, stored, linked, placeholder, local) ?: placeholder
    }
}
