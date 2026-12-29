package app.n_zik.android.playback.radio

import android.content.Context
import androidx.media3.common.MediaItem
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.provisionalExplicitMarker
import app.n_zik.android.playback.services.streaming.readCommittedPlaybackMarkers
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
    Database.asyncTransaction {
        if (getActiveProfile(context) != profile || FILE_NAME != fileNameForProfile(profile)) return@asyncTransaction
        val latest = readCommittedPlaybackMarkers(mediaItems.map(MediaItem::mediaId))
        for (item in mediaItems) {
            val wouldClearExplicit = latest[item.mediaId] == CommittedExplicitMarker.Explicit &&
                item.provisionalExplicitMarker() != true
            if (wouldClearExplicit) {
                Database.insertIgnore(
                    item, autoFix = true, preparedArtwork = null, reconcileExistingIdentity = false,
                )
            } else {
                Database.insertIgnore(item)
            }
        }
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
