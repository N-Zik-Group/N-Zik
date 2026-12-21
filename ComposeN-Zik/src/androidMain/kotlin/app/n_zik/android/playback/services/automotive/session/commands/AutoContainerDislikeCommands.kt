package app.n_zik.android.playback.services.automotive.session.commands

import android.content.Context
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity

@UnstableApi
internal suspend fun toggleAutoContainerDislike(
    database: Database,
    context: Context,
    owner: ProfileStorageIdentity,
    containerId: String,
    action: String,
    stillOwned: () -> Boolean,
): SessionResult = try {
    val changed = database.awaitWriteBatch {
        if (!stillOwned() || !ProfileWorkOwner.isBound(context, owner) ||
            Database.FILE_NAME != Database.fileNameForProfile(owner.id)
        ) return@awaitWriteBatch 0
        if (action == AutoSessionConstants.ACTION_DISLIKE_ALBUM) albumTable.toggleDislike(containerId)
        else artistTable.toggleDislike(containerId)
    }
    SessionResult(if (changed > 0) SessionResult.RESULT_SUCCESS else SessionError.ERROR_BAD_VALUE)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("AutoSessionCallback").w(error, "Could not change container dislike")
    SessionResult(SessionError.ERROR_UNKNOWN)
}

@UnstableApi
internal suspend fun removeAutoContainerDislike(
    database: Database,
    context: Context,
    owner: ProfileStorageIdentity,
    mediaId: String,
    type: Int,
    isCurrentEpoch: () -> Boolean,
    onChanged: () -> Unit,
): SessionResult = try {
    val changed = database.awaitWriteBatch {
        if (!isCurrentEpoch() || !ProfileWorkOwner.isBound(context, owner)) return@awaitWriteBatch 0
        val id = mediaId.substringAfter('/', "")
        when (type) {
            MediaMetadata.MEDIA_TYPE_ALBUM -> albumTable.removeDislike(id)
            MediaMetadata.MEDIA_TYPE_ARTIST -> artistTable.removeDislike(id)
            else -> 0
        }
    }
    if (changed == 0) {
        SessionResult(SessionError.ERROR_BAD_VALUE)
    } else {
        if (ProfileWorkOwner.isBound(context, owner)) onChanged()
        SessionResult(SessionResult.RESULT_SUCCESS)
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("AutoSessionCallback").w(error, "Could not remove container dislike")
    SessionResult(SessionError.ERROR_UNKNOWN)
}
