package app.n_zik.android.playback.radio

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.normalizedSongId
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.data.database.writes.fetchMissingAlbumYear
import app.n_zik.android.data.database.writes.mergeMediaItem
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.committedExplicitMarker
import app.n_zik.android.playback.services.streaming.provisionalExplicitMarker
import app.n_zik.innertube.Innertube

internal data class LoadedRadioPage(
    val batch: RadioPageBatch,
    val mediaItems: List<MediaItem>,
    val filteredItems: List<MediaItem>,
)

internal suspend fun NZikRadio.fetchRadioPage(
    context: Context,
    source: String,
    videoId: String,
    seedId: String,
    initialPlaylistId: String?,
    resume: RadioPageResume?,
    filter: Innertube.RadioFilter?,
    append: Boolean,
    recoverEmptySeed: Boolean,
    ownsUnchangedQueue: () -> Boolean,
): LoadedRadioPage? = withContext(fetchDispatcher) {
    if (!isNetworkConnected(context)) {
        Timber.tag("NZikRadio").d("Radio fetch skipped, no network (source=%s)", source)
        return@withContext null
    }
    if (resume is BufferedRadioPage) {
        val batch = RadioPageBatch(resume.playlistId, emptyList(), resume.cursor, resume.generated)
        val filtered = discoverFilter(
            resume.items, generated = false, append = true, bufferedFinite = !resume.generated,
        )
        return@withContext LoadedRadioPage(batch, resume.items, filtered)
    }
    val initialRetry = resume as? RadioInitialRetry
    val requestVideoId = if (initialRetry == null) videoId else seedId
    val playlistId = if (initialRetry == null) initialPlaylistId else initialRetry.playlistId
    val batch = loadUpNextPages(
        requestVideoId, playlistId, resume as? RadioPageCursor, filter?.params,
        recoverEmptySeed = recoverEmptySeed,
    ) {
        withContext(NzikDispatchers.UI.immediate) { ownsUnchangedQueue() }
    }
    val items = batch.songs.map {
        if (batch.generated) it.asMediaItem.fromSurface(PlaybackSurface.Radio) else it.asMediaItem
    }
    val filtered = if (items.isEmpty()) items else discoverFilter(items, batch.generated, append, replacingFeed = filter != null)
    LoadedRadioPage(batch, items, filtered)
}

internal fun storeRadioItems(context: Context, profile: String, mediaItems: List<MediaItem>) {
    if (mediaItems.isEmpty()) return
    Database.asyncTransaction {
        insertRadioPage(mediaItems, isCurrent = {
            !isClosed && getActiveProfile(context) == profile && FILE_NAME == fileNameForProfile(profile)
        })
    }
}

/** Only launch year lookups for the final missing years of a committed page. */
internal suspend fun Database.insertRadioPage(
    mediaItems: List<MediaItem>,
    isCurrent: () -> Boolean = { true },
    requestYear: (Album) -> Unit = { fetchMissingAlbumYear(it.id, it, isCurrent) },
) {
    if (mediaItems.isEmpty() || !isCurrent()) return
    val missing = linkedMapOf<String, Album>()
    transaction {
        mergeRadioItems(mediaItems) { album ->
            if (album.year.isNullOrBlank()) missing[album.id] = album else missing.remove(album.id)
        }
    }
    for (album in missing.values) {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) return
        requestYear(album)
    }
}

/** Marker decisions use the page's starting snapshot, while repeated tracks merge in source order. */
private suspend fun Database.mergeRadioItems(mediaItems: List<MediaItem>, onAlbum: (Album) -> Unit) {
    val ids = buildSet {
        for (item in mediaItems) {
            add(item.mediaId)
            add(item.normalizedSongId)
        }
    }
    val songs = ids.readInBatches(songTable::findByIdsDirect).associateByTo(mutableMapOf(), Song::id)
    val explicit = songs.values.filter { it.title.committedExplicitMarker() == CommittedExplicitMarker.Explicit }
        .mapTo(mutableSetOf(), Song::id)
    for (item in mediaItems) {
        val id = item.normalizedSongId
        val wouldClearExplicit = item.mediaId in explicit && item.provisionalExplicitMarker() != true
        songs[id] = mergeMediaItem(
            item, songs[id], preparedArtwork = null, reconcileExistingIdentity = !wouldClearExplicit, onAlbum = onAlbum,
        )
    }
}

internal fun RadioPageBatch.remainingSeedPages(previous: RadioPageResume?, budget: Int): Int {
    if (!generated || previous is BufferedRadioPage) return budget
    val before = (previous as? RadioPageCursor)?.completedTokens?.size ?: 0
    return if ((cursor?.completedTokens?.size ?: 0) > before) budget - 1 else budget
}

internal fun RadioPageResume.shouldRetrySeed(
    previous: RadioPageResume?,
    continuationFailed: Boolean,
    needsSeedRetry: Boolean,
    pagesRemaining: Int,
): Boolean {
    if (this is BufferedRadioPage) return false
    if (previous == null && (this is RadioInitialRetry || continuationFailed || !generated)) return true
    return this is RadioPageCursor && generated && !continuationFailed && needsSeedRetry && pagesRemaining > 0
}
