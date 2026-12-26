package app.n_zik.android.playback.services.automotive.session.selection

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.playback.services.automotive.session.artwork.autoQueueLimit
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.feature.home.screen.songs.projectHomeLibrarySongs
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.models.Song
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.asSong
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.services.automotive.browse.playlist.isUnmatchedPlaylistImport
import app.n_zik.android.playback.services.automotive.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.mapping.CancellableAutoMediaItemMapper
import app.n_zik.android.playback.services.isLocal
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.searchPage
import app.n_zik.innertube.requests.playback.song
import app.n_zik.innertube.utils.from

/** Resolves automotive voice and supported links into canonical, eligible playback items. */
internal class AutoPlaybackRequestResolver(
    private val context: Context,
    private val database: Database,
    private val access: AutoAccessPolicy,
) {
    suspend fun resolve(metadata: MediaItem.RequestMetadata): List<MediaItem> = try {
        val uri = metadata.mediaUri
        if (uri != null) {
            val id = youtubeId(uri)
            if (id == null) emptyList() else {
                val local = database.songTable.findById(id).first()?.takeUnless(Song::isUnmatchedPlaylistImport)
                val song = local ?: if (access.online) Innertube.song(id)?.getOrThrow()?.asSong else null
                eligible(listOfNotNull(song), PlaybackSurface.Link)
            }
        } else {
            val query = metadata.searchQuery?.trim().orEmpty()
            if (query.isBlank()) emptyList() else {
                val local = eligible(libraryMatches(query), PlaybackSurface.LocalSearch)
                if (local.isNotEmpty() || !access.online) local else {
                    val songs = Innertube.searchPage<Innertube.SongItem>(query, Innertube.SearchFilter.Song.value) {
                        Innertube.SongItem.from(it)
                    }?.getOrThrow()?.items.orEmpty().map { it.asSong }
                    eligible(songs, PlaybackSurface.OnlineSearch)
                }
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Timber.tag("AutoPlaybackRequestResolver").w(error, "Unable to resolve automotive playback request")
        throw error
    }

    /** Shared matching keeps voice and browse results consistent without a remote fallback. */
    internal suspend fun libraryMatches(query: String): List<Song> {
        if (query.isBlank()) return emptyList()
        // The shared DAO treats these characters as LIKE wildcards.
        val needsLiteralCheck = '%' in query || '_' in query
        val matches = database.songTable.findAllTitleArtistContains(query).first()
            .filter { song ->
                !needsLiteralCheck ||
                    song.cleanTitle().contains(query, ignoreCase = true) ||
                    song.cleanArtistsText().contains(query, ignoreCase = true)
            }
            .sortedBy { if (it.cleanTitle().equals(query, ignoreCase = true)) 0 else 1 }
        return if (matches.any(Song::isLocal)) {
            projectHomeLibrarySongs(matches, context.scanDeviceLibrary().songIds)
        } else matches
    }

    private suspend fun eligible(songs: List<Song>, surface: PlaybackSurface): List<MediaItem> {
        val parental = context.preferences.getBoolean(parentalControlEnabledKey, false)
        val candidates = songs.filter { !it.isUnmatchedPlaylistImport() && (!parental || !it.title.hasExplicitPrefix()) }
        val identities = candidates.map { MediaItem.Builder().setMediaId(it.id).build() }
        return access.eligible(identities, AutoSessionConstants.ID_SEARCH_SONGS).take(context.autoQueueLimit()).map { eligible ->
            val song = candidates[eligible.index]
            CancellableAutoMediaItemMapper.mapSongToMediaItem(song, loadArtwork = song.isLocal).fromSurface(surface)
        }
    }

    companion object {
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

        internal fun youtubeId(uri: Uri): String? {
            if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.userInfo != null ||
                uri.port !in setOf(-1, 80, 443)) return null
            val id = when (uri.host?.lowercase()) {
                "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" ->
                    if (uri.path == "/watch" && uri.getQueryParameters("v").size == 1) uri.getQueryParameter("v") else null
                "youtu.be" -> uri.pathSegments.singleOrNull()
                else -> null
            }
            return id?.takeIf(VIDEO_ID::matches)
        }
    }
}
