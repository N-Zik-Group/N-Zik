package app.n_zik.android.data.sync

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.models.Album
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.string
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.commands.PrivateTrack
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.commands.refreshedPrivateTracks
import app.n_zik.innertube.commands.uploadPrivateTrack
import app.n_zik.android.core.media.completed
import app.n_zik.innertube.utils.completed

internal suspend fun loadPrivateTracks(action: YouTubeAction, previous: List<PrivateTrack>, confirmed: Int) =
    withContext(NzikDispatchers.DATA) { action.refreshedPrivateTracks(previous, confirmed) }

internal suspend fun uploadPrivateTrack(
    action: YouTubeAction,
    resolver: ContentResolver,
    uri: Uri,
    progress: (String, Int) -> Unit,
) = withContext(NzikDispatchers.DATA) {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val fields = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
    val (name, size) = checkNotNull(resolver.query(uri, fields, null, null, null)).use { cursor ->
        check(cursor.moveToFirst())
        requireNotNull(cursor.getString(0)) to cursor.getLong(1)
    }
    require(name.isNotBlank() && name.none { it.isISOControl() || it in "/\\" })
    progress(name, 0)
    require(name.substringAfterLast('.').lowercase() in setOf("mp3", "m4a", "flac", "ogg", "wma"))
    action.uploadPrivateTrack(name, size, { checkNotNull(resolver.openInputStream(uri)) }) { sent ->
        progress(name, (100.0 * sent / size).toInt().coerceAtMost(99))
    }
}

internal suspend fun importYTMLibrarySongsWork(force: Boolean, showDetails: Boolean): Boolean =
    importLibraryTracks(YouTubeImportTarget.LibrarySongs, "FEmusic_liked_videos",
        R.string.sync_fetch_library_songs_failed, force, showDetails)

internal suspend fun importYTMUploadedSongsWork(force: Boolean, showDetails: Boolean): Boolean =
    importLibraryTracks(YouTubeImportTarget.UploadedSongs, "FEmusic_library_privately_owned_tracks",
        R.string.sync_fetch_uploaded_songs_failed, force, showDetails)

private suspend fun importLibraryTracks(
    target: YouTubeImportTarget,
    browseId: String,
    fetchFailure: Int,
    force: Boolean,
    showDetails: Boolean,
): Boolean = withContext(NzikDispatchers.DATA) {
    if (!target.canStart(force)) return@withContext false
    if (showDetails) Toaster.i(R.string.sync_running_status, Toast.LENGTH_LONG)

    val page = Innertube.library(browseId, requireLibraryRenderer = true).completed().getOrThrowRetriable()
    if (page == null) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(fetchFailure)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    val songs = page.items.filterIsInstance<Innertube.SongItem>()
    songs.forEach { Database.insertIgnore(it.asMediaItem) }
    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_songs_imported, songs.size)
    Timber.tag("SyncYTMusicUtils").d("Imported %d songs for %s", songs.size, target.feature)
    if (showDetails) Toaster.done()
    target.markCompleted()
    true
}

internal suspend fun importYTMUploadedAlbumsWork(force: Boolean, showDetails: Boolean): Boolean = withContext(NzikDispatchers.DATA) {
    val target = YouTubeImportTarget.UploadedAlbums
    if (!target.canStart(force)) return@withContext false

    if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

    val page = Innertube.library("FEmusic_library_privately_owned_releases", requireLibraryRenderer = true).completed().getOrThrowRetriable()
    if (page == null) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_uploaded_albums_failed)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    val ytmAlbums = page.items.filterIsInstance<Innertube.AlbumItem>()
    Timber.tag("SyncYTMusicUtils").d("YTM uploaded albums: ${ytmAlbums.size}")
    mergeYouTubeAlbums(ytmAlbums, liked = false)

    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_albums_imported, ytmAlbums.size)

    Timber.tag("SyncYTMusicUtils").d("importYTMUploadedAlbums completed: ${ytmAlbums.size} albums imported")
    if (showDetails) Toaster.done()
    target.markCompleted()
    true
}

/** Read live edits and reconcile membership in one transaction after the network request. */
internal suspend fun mergeYouTubeAlbums(
    albums: List<Innertube.AlbumItem>,
    liked: Boolean,
) {
    val remoteKeys = albums.mapTo(mutableSetOf()) { it.key }
    Database.transaction {
        val stored =
            remoteKeys
                .readInBatches(albumTable::findByIdsDirect)
                .associateByTo(mutableMapOf(), Album::id)
        for (remote in albums) {
            val current = stored[remote.key]
            val bookmark = current?.bookmarkedAt ?: if (liked) System.currentTimeMillis() else null
            stored[remote.key] =
                if (current == null) {
                    Album(
                        id = remote.key,
                        title = remote.title,
                        thumbnailUrl = remote.thumbnail?.url,
                        bookmarkedAt = bookmark,
                        year = remote.year,
                        authorsText = remote.authors?.joinToString(", ") { it.name.orEmpty() }.takeIf { !it.isNullOrBlank() },
                        isYoutubeAlbum = true,
                    ).also { albumTable.upsert(it) }
                } else {
                    current
                        .copy(
                            isYoutubeAlbum = true,
                            bookmarkedAt = bookmark,
                            thumbnailUrl =
                                PropUtils.retainIfModified(current.thumbnailUrl, remote.thumbnail?.url)
                                    ?: current.thumbnailUrl,
                        ).also { albumTable.updateReplace(it) }
                }
        }
        val removed =
            albumTable
                .all()
                .first()
                .filter { it.isYoutubeAlbum && it.id !in remoteKeys }
                .map { it.copy(isYoutubeAlbum = false, bookmarkedAt = if (liked) null else it.bookmarkedAt) }
        if (removed.isNotEmpty()) albumTable.updateReplace(removed)
    }
}

internal suspend fun importYTMEpisodesForLaterWork(force: Boolean, showDetails: Boolean): Boolean = withContext(NzikDispatchers.DATA) {
    val target = YouTubeImportTarget.Episodes
    if (!target.canStart(force)) return@withContext false

    if (showDetails) Toaster.i( R.string.sync_running_status, Toast.LENGTH_LONG )

    val page = YtMusic.getPlaylist(playlistId = "SE", forceAccount = true).completed().getOrThrowRetriable()
    if (page == null) {
        coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Text(R.string.sync_fetch_episodes_failed)
        if (showDetails) Toaster.e(R.string.sync_failed)
        return@withContext false
    }

    val episodes = page.songs
    Timber.tag("SyncYTMusicUtils").d("YTM episodes for later: ${episodes.size}")

    episodes.forEach { episode ->
        Database.insertIgnore( episode.asMediaItem )
    }

    coroutineContext[SyncDetailCapture]?.detail = SyncStatusDetail.Count(R.plurals.sync_detail_episodes, episodes.size)

    Timber.tag("SyncYTMusicUtils").d("importYTMEpisodesForLater completed: ${episodes.size} episodes")
    if (showDetails) Toaster.done()
    target.markCompleted()
    true
}
