package app.n_zik.android.playback.services.automotive.session.queue

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.playback.services.automotive.session.artwork.autoQueueLimit
import app.n_zik.android.playback.services.automotive.session.artwork.enrichAutoSelectionMetadata
import app.n_zik.android.playback.services.automotive.session.artwork.limitQueue
import app.n_zik.android.playback.services.automotive.session.artwork.permittedQueue
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.selection.AutoSelectionResolver
import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.selection.AutoSelectionStore
import app.n_zik.android.data.profiles.preferences.getActiveProfile

@UnstableApi
internal suspend fun resolveAutoQueueSelection(
    context: Context,
    database: Database,
    mediaItems: MutableList<MediaItem>,
    selected: MediaItem?,
    startIndex: Int,
    startPositionMs: Long,
    selectionStore: AutoSelectionStore,
    selectionResolver: AutoSelectionResolver,
    accessPolicy: () -> AutoAccessPolicy,
    currentAccessEpoch: () -> Long,
): MediaSession.MediaItemsWithStartPosition {
    val requestProfile = getActiveProfile(context)
    val epoch = currentAccessEpoch()
    val selectedId = selected?.mediaId
    val scopedAction = selectedId?.let(AutoMediaIdContract::isScopedAction) == true
    val capture = selectedId?.let {
        if (scopedAction) selectionStore.resolveAction(it)
        else selectionStore.resolve(it)
    }
    val resolved = selectionResolver.resolve(mediaItems, startIndex, startPositionMs)
    val eligible = accessPolicy().eligible(resolved.mediaItems)
    val retainedIndex = eligible.indexOfFirst { it.index == resolved.startIndex }
    val result = if (retainedIndex < 0) {
        MediaSession.MediaItemsWithStartPosition(emptyList(), 0, startPositionMs)
    } else MediaSession.MediaItemsWithStartPosition(eligible.map { it.value }, retainedIndex, resolved.startPositionMs)
    val limited = result.limitQueue(context.autoQueueLimit())
    val credited = enrichAutoSelectionMetadata(context, database, requestProfile, limited, capture != null)
    val currentCapture = selectedId?.let {
        if (scopedAction) selectionStore.resolveAction(it)
        else selectionStore.resolve(it)
    }
    val parentalControl = AutoParentalControl(context)
    if (getActiveProfile(context) != requestProfile || epoch != currentAccessEpoch() ||
        (capture != null && currentCapture?.items !== capture.items)) {
        Timber.tag("AutoSessionCallback").w("Access or capture changed before automotive queue publication")
        throw CancellationException("Automotive queue publication invalidated")
    }
    return parentalControl.permittedQueue(
        credited,
        limited.startIndex,
        limited.startPositionMs,
    )
}
