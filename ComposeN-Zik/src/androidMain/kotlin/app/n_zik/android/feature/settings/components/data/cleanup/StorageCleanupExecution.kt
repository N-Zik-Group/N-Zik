package app.n_zik.android.feature.settings.components.data.cleanup

import android.content.Context
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.downloads.cleanup.InactiveDownloadCleanup
import app.n_zik.android.data.profiles.cleanup.CleanupAction
import app.n_zik.android.data.profiles.cleanup.CleanupResult
import app.n_zik.android.data.profiles.cleanup.cleanConfirmedFiles
import app.n_zik.android.data.profiles.cleanup.cleanLiveFiles
import app.n_zik.android.data.profiles.cleanup.cleanNetworkCaches
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.feature.rewind.screen.share.withRewindCaptures
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestart
import app.n_zik.android.feature.settings.components.data.space.clearFetchedLyrics
import app.n_zik.android.playback.services.PlayerServiceModern

@UnstableApi
internal class StorageCleanupExecution(
    private val context: Context,
    private val targets: List<CleanupPlanItem>,
    private val planTargets: List<CleanupPlanItem>,
    private val binder: PlayerServiceModern.Binder?,
    private val restartPlayer: SettingsPlayerRestart?,
) {
    private val pairedMediaResults = mutableMapOf<InactiveDownloadCleanup.Target, CleanupResult>()
    private val activeMediaResults = mutableMapOf<ProfileStorageIdentity, Pair<CleanupResult?, CleanupResult?>>()

    suspend fun execute(item: CleanupPlanItem): CleanupResult {
        return try {
            val inactive = item.target as? ConfirmedStorageTarget.InactiveMedia
            inactive?.let { pairedMediaResults[it.target] }?.let { return it }
            val owner = item.profile?.identity
            if (owner != null && profileStorageIdentity(context, owner.id) != owner) {
                return CleanupResult.TARGET_CHANGED
            }
            if (owner != null && hasUnpublishedCleanupCopy(context, owner, item.action)) {
                return CleanupResult.SKIPPED
            }
            clean(item, owner)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed profile storage")
            CleanupResult.FAILED
        }
    }

    private suspend fun clean(item: CleanupPlanItem, owner: ProfileStorageIdentity?): CleanupResult {
        return when (val target = item.target) {
            null -> CleanupResult.SKIPPED
            is ConfirmedStorageTarget.FileSet -> {
                if (item.action == CleanupAction.TEMPORARY_FILES) {
                    withRewindCaptures { cleanConfirmedFiles(context, target.target) }
                } else cleanConfirmedFiles(context, target.target)
            }
            is ConfirmedStorageTarget.LiveFiles -> {
                if (item.action == CleanupAction.NETWORK) cleanNetworkCaches(context, target.target)
                else cleanLiveFiles(context, target.target, target.imageRevision)
            }
            is ConfirmedStorageTarget.Lyrics -> clearFetchedLyrics(context, target.target)
            is ConfirmedStorageTarget.InactiveMedia -> cleanInactive(item, target, owner)
            is ConfirmedStorageTarget.ActiveStreaming, is ConfirmedStorageTarget.ActiveDownloads ->
                cleanActive(target, checkNotNull(owner))
        }
    }

    private suspend fun cleanInactive(
        item: CleanupPlanItem,
        target: ConfirmedStorageTarget.InactiveMedia,
        owner: ProfileStorageIdentity?,
    ): CleanupResult {
        return DatabaseRestoreJournal.withProfileStorageMutation(context) {
            val other = planTargets.firstOrNull { candidate ->
                candidate.action != item.action && candidate.profile?.identity == owner &&
                    candidate.target is ConfirmedStorageTarget.InactiveMedia
            }
            val otherMedia = other?.target as? ConfirmedStorageTarget.InactiveMedia
            if (other != null && otherMedia != null && owner != null &&
                !hasUnpublishedCleanupCopy(context, owner, other.action)
            ) {
                val (first, second) = InactiveDownloadCleanup.executeTogether(context, target.target, otherMedia.target)
                pairedMediaResults[otherMedia.target] = second.asCleanupResult()
                first.asCleanupResult()
            } else if (InactiveDownloadCleanup.execute(context, target.target)) CleanupResult.COMPLETED
            else CleanupResult.SKIPPED
        }
    }

    private suspend fun cleanActive(
        target: ConfirmedStorageTarget,
        activeOwner: ProfileStorageIdentity,
    ): CleanupResult {
        val (streaming, downloads) = activeMediaResults.getOrPut(activeOwner) {
            val ready = targets.filter { candidate ->
                candidate.profile?.identity == activeOwner &&
                    (candidate.target is ConfirmedStorageTarget.ActiveStreaming ||
                        candidate.target is ConfirmedStorageTarget.ActiveDownloads) &&
                    !hasUnpublishedCleanupCopy(context, activeOwner, candidate.action)
            }
            cleanActiveMedia(
                context,
                ready.firstNotNullOfOrNull { it.target as? ConfirmedStorageTarget.ActiveStreaming },
                ready.firstNotNullOfOrNull { it.target as? ConfirmedStorageTarget.ActiveDownloads },
                binder,
                restartPlayer,
            )
        }
        return (if (target is ConfirmedStorageTarget.ActiveStreaming) streaming else downloads)
            ?: CleanupResult.SKIPPED
    }
}

private fun Result<Boolean>.asCleanupResult(): CleanupResult = fold(
    onSuccess = { if (it) CleanupResult.COMPLETED else CleanupResult.SKIPPED },
    onFailure = { error ->
        if (error is CancellationException) throw error
        Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed inactive media cache")
        CleanupResult.FAILED
    },
)
