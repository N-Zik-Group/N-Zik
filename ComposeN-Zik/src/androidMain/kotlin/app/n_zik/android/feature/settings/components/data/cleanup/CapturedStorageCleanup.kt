package app.n_zik.android.feature.settings.components.data.cleanup

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.normalizedSongId
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.downloads.cleanup.ActiveDownloadCleanup
import app.n_zik.android.data.downloads.cleanup.InactiveDownloadCleanup
import app.n_zik.android.data.profiles.cleanup.CleanupAction
import app.n_zik.android.data.profiles.cleanup.CleanupResult
import app.n_zik.android.data.profiles.cleanup.WaveformCleanupTarget
import app.n_zik.android.data.profiles.cleanup.captureFiles
import app.n_zik.android.data.profiles.cleanup.cleanConfirmedFiles
import app.n_zik.android.data.profiles.cleanup.cleanLiveFiles
import app.n_zik.android.data.profiles.cleanup.cleanNetworkCaches
import app.n_zik.android.data.profiles.preferences.isLegacyStorageShared
import app.n_zik.android.data.profiles.storage.ProfileCacheLocationMigration
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.storage.isProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.feature.rewind.screen.share.withRewindCaptures
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestart
import app.n_zik.android.feature.settings.components.data.space.FetchedLyricsCleanup
import app.n_zik.android.feature.settings.components.data.space.ProfileStorageUsage
import app.n_zik.android.feature.settings.components.data.space.captureFetchedLyrics
import app.n_zik.android.feature.settings.components.data.space.clearFetchedLyrics
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup

private fun CleanupAction.transferredItem(): ProfileDataItem? = when (this) {
    CleanupAction.IMAGES -> ProfileDataItem.IMAGES
    CleanupAction.STREAMING -> ProfileDataItem.MEDIA_CACHE
    CleanupAction.DOWNLOADS -> ProfileDataItem.DOWNLOADS
    else -> null
}

internal fun hasUnpublishedCleanupCopy(context: Context, identity: ProfileStorageIdentity, action: CleanupAction): Boolean =
    action.transferredItem()?.let { item ->
        DatabaseRestoreJournal.withProfileStorageMutation(context) {
            ProfileCacheLocationMigration.verifiedUnpublishedCopies(context, identity, item).isNotEmpty()
        }
    } == true

@UnstableApi
internal suspend fun cleanActiveMedia(
    context: Context,
    streaming: ConfirmedStorageTarget.ActiveStreaming?,
    downloads: ConfirmedStorageTarget.ActiveDownloads?,
    binder: PlayerServiceModern.Binder?,
    restart: SettingsPlayerRestart?,
): Pair<CleanupResult?, CleanupResult?> {
    val (mediaId, playing) = withContext(NzikDispatchers.UI) {
        val player = binder?.player
        val item = player?.currentMediaItem
        val reading = player?.playWhenReady == true &&
            player.playbackState in setOf(Player.STATE_BUFFERING, Player.STATE_READY)
        item?.mediaId to item?.normalizedSongId?.takeIf { reading }
    }
    val streamed = streaming?.let {
        cleanStorageOr(ActiveStreamingCleanup.Outcome.FAILED) {
            ActiveStreamingCleanup.removeConfirmed(context, it.target, binder?.streamingCleanupCache, playing)
        }
    }
    val streamingUsesPlayer = streamed == ActiveStreamingCleanup.Outcome.BUSY
    val downloadsUsePlayer = downloads?.let {
        it.includesPlaying && (it.target.hasProtectedEntries || it.target.protects(mediaId))
    } == true
    if (binder == null || restart == null || (!streamingUsesPlayer && !downloadsUsePlayer)) {
        val downloaded = downloads?.let {
            cleanStorageOr(CleanupResult.FAILED) {
                ActiveDownloadCleanup.execute(context, it.target) { binder?.player?.currentMediaItem?.mediaId }
                    .asCleanupResult(it.target.hasProtectedEntries)
            }
        }
        return streamed?.asCleanupResult() to downloaded
    }

    val streamingCleanup = CompletableDeferred<ActiveStreamingCleanup.Outcome>()
    val downloadCleanup = CompletableDeferred<CleanupResult>()
    val replacement = CompletableDeferred<Boolean>()
    val afterPlaybackStops: ((ActiveStreamingCleanup.BoundCache?) -> Unit)? = if (streamingUsesPlayer && streaming != null) {
        { bound ->
            streamingCleanup.complete(
                runCatching { ActiveStreamingCleanup.removeConfirmed(context, streaming.target, bound, playing = null) }
                    .getOrElse { error ->
                        Timber.tag("DataStorageCleanup").w(error, "Could not clean the stopped player's streaming cache")
                        ActiveStreamingCleanup.Outcome.FAILED
                    },
            )
        }
    } else null
    val afterDestruction: (suspend () -> Unit)? = downloads?.let { confirmed ->
        suspend {
            downloadCleanup.complete(cleanStorageOr(CleanupResult.FAILED) {
                if (confirmed.includesPlaying) {
                    ActiveDownloadCleanup.executeAfterPlayerDestruction(context, confirmed.target).asCleanupResult()
                } else {
                    ActiveDownloadCleanup.execute(context, confirmed.target) { null }
                        .asCleanupResult(confirmed.target.hasProtectedEntries)
                }
            })
            Unit
        }
    }
    withContext(NzikDispatchers.UI) {
        restart(binder, afterPlaybackStops, afterDestruction) { replacement.complete(it) }
    }
    val restored = replacement.await()
    val streamingResult = streaming?.let {
        when {
            !isCurrentProcessStorageProfile(context, it.target.bound.owner) -> CleanupResult.TARGET_CHANGED
            !streamingUsesPlayer -> streamed?.asCleanupResult()
            restored && streamingCleanup.isCompleted -> streamingCleanup.await().asCleanupResult()
            else -> CleanupResult.FAILED
        }
    }
    val downloadResult = downloads?.let {
        when {
            !isCurrentProcessStorageProfile(context, it.target.commands.consumer) -> CleanupResult.TARGET_CHANGED
            restored && downloadCleanup.isCompleted -> downloadCleanup.await()
            else -> CleanupResult.FAILED
        }
    }
    return streamingResult to downloadResult
}

private suspend fun <T> cleanStorageOr(failure: T, action: suspend () -> T): T = try {
    action()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed active media cache")
    failure
}

private fun ActiveStreamingCleanup.Outcome.asCleanupResult(): CleanupResult = when (this) {
    ActiveStreamingCleanup.Outcome.COMPLETED -> CleanupResult.COMPLETED
    ActiveStreamingCleanup.Outcome.TARGET_CHANGED -> CleanupResult.TARGET_CHANGED
    ActiveStreamingCleanup.Outcome.BUSY, ActiveStreamingCleanup.Outcome.FAILED -> CleanupResult.FAILED
}

private fun ActiveDownloadCleanup.Outcome.asCleanupResult(keptPlaying: Boolean = false): CleanupResult = when (this) {
    ActiveDownloadCleanup.Outcome.COMPLETED -> if (keptPlaying) CleanupResult.SKIPPED else CleanupResult.COMPLETED
    ActiveDownloadCleanup.Outcome.SKIPPED -> CleanupResult.SKIPPED
    ActiveDownloadCleanup.Outcome.FAILED -> CleanupResult.FAILED
}

private val verifiedActions = setOf(
    CleanupAction.IMAGES, CleanupAction.STREAMING, CleanupAction.DOWNLOADS, CleanupAction.WAVEFORMS, CleanupAction.DIAGNOSTIC_LOGS,
    CleanupAction.TEMPORARY_FILES, CleanupAction.NETWORK, CleanupAction.LYRICS,
)

internal sealed interface ConfirmedStorageTarget {
    val files: List<String>

    data class FileSet(val target: List<WaveformCleanupTarget>) : ConfirmedStorageTarget {
        override val files get() = target.flatMap { root -> root.files.map { "${root.directory.name}/${it.name}" } }
    }

    data class LiveFiles(val target: List<WaveformCleanupTarget>, val imageRevision: Long? = null) : ConfirmedStorageTarget {
        override val files get() = target.flatMap { root -> root.files.map { "${root.directory.name}/${it.name}" } }
    }

    data class Lyrics(val target: FetchedLyricsCleanup) : ConfirmedStorageTarget {
        override val files get() = listOf(target.owner.id)
    }

    data class InactiveMedia(val target: InactiveDownloadCleanup.Target) : ConfirmedStorageTarget {
        override val files get() = target.displayedFiles
    }

    data class ActiveStreaming(val target: ActiveStreamingCleanup.Target) : ConfirmedStorageTarget {
        override val files get() = target.displayedFiles
    }

    data class ActiveDownloads(
        val target: ActiveDownloadCleanup.Target,
        val includesPlaying: Boolean,
    ) : ConfirmedStorageTarget {
        override val files get() = target.confirmedEntries(includesPlaying).flatMap { entry ->
            listOf(entry.request.id) + entry.spans.map { it.file.relativeTo(target.root).invariantSeparatorsPath }
        }
    }
}

internal data class CleanupPlanItem(
    val profile: ProfileStorageUsage?,
    val action: CleanupAction,
    val target: ConfirmedStorageTarget?,
    val blockedReason: Int? = null,
)

private fun Result<Boolean>.asCleanupResult(): CleanupResult = fold(
    onSuccess = { if (it) CleanupResult.COMPLETED else CleanupResult.SKIPPED },
    onFailure = { error ->
        if (error is CancellationException) throw error
        Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed inactive media cache")
        CleanupResult.FAILED
    },
)

private fun unavailableReason(context: Context, profile: ProfileStorageUsage, action: CleanupAction): Int? =
    when {
        action == CleanupAction.IMAGES && isLegacyStorageShared(context, profile.identity.id, ProfileDataItem.IMAGES) ->
            R.string.storage_cleanup_separation_pending
        action == CleanupAction.WAVEFORMS && ProfileDataItem.WAVEFORMS in profile.sharedItems ->
            R.string.storage_cleanup_separation_pending
        action == CleanupAction.DOWNLOADS && ProfileDataItem.DOWNLOADS in profile.sharedItems ->
            R.string.storage_cleanup_separation_pending
        action == CleanupAction.STREAMING && ProfileDataItem.MEDIA_CACHE in profile.sharedItems ->
            R.string.storage_cleanup_separation_pending
        action !in verifiedActions && action != CleanupAction.ALL -> R.string.storage_cleanup_unverified
        else -> null
    }

@UnstableApi
private suspend fun inspectCleanup(
    context: Context,
    profile: ProfileStorageUsage,
    action: CleanupAction,
    binder: PlayerServiceModern.Binder?,
): CleanupPlanItem? {
    var reason = unavailableReason(context, profile, action)
    val streaming = binder?.streamingCleanupCache
    val hasData = withContext(NzikDispatchers.DATA) {
        try {
            when (action) {
                CleanupAction.DOWNLOADS, CleanupAction.STREAMING -> {
                    val kind = if (action == CleanupAction.DOWNLOADS) InactiveDownloadCleanup.Kind.DOWNLOADS
                        else InactiveDownloadCleanup.Kind.STREAMING
                    val onDisk = InactiveDownloadCleanup.hasData(context, profile.identity, kind)
                    onDisk || (reason == null && binder != null && isProcessStorageProfile(context, profile.identity.id) &&
                        if (action == CleanupAction.DOWNLOADS) ActiveDownloadCleanup.hasEntries(context)
                        else ActiveStreamingCleanup.hasData(context, profile.identity, streaming))
                }
                else -> captureFiles(context, profile.identity, action, presenceOnly = true)
                    .orEmpty().any { it.files.isNotEmpty() }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("DataStorageCleanup").w(error, "Could not inspect a cleanup category")
            reason = R.string.storage_cleanup_unverified
            profile.bytes.getOrDefault(action.category(), 0L) > 0L
        }
    }
    if (!hasData) {
        if (action.category() !in profile.fileCategories) return null
        return CleanupPlanItem(profile, action, null, reason ?: R.string.storage_cleanup_unverified)
    }
    return CleanupPlanItem(profile, action, null, reason)
}

@UnstableApi
private suspend fun captureCleanup(
    context: Context,
    profile: ProfileStorageUsage,
    action: CleanupAction,
    binder: PlayerServiceModern.Binder?,
    restartPlayer: SettingsPlayerRestart?,
): CleanupPlanItem {
    val blocked = unavailableReason(context, profile, action)
    if (blocked != null) return CleanupPlanItem(profile, action, null, blocked)
    return try {
        if (withContext(NzikDispatchers.DATA) { hasUnpublishedCleanupCopy(context, profile.identity, action) }) {
            return CleanupPlanItem(profile, action, null, R.string.settings_cache_location_change_pending)
        }
        val target = withContext(NzikDispatchers.DATA) {
            if (action == CleanupAction.DOWNLOADS || action == CleanupAction.STREAMING) {
                val kind = if (action == CleanupAction.DOWNLOADS) InactiveDownloadCleanup.Kind.DOWNLOADS
                    else InactiveDownloadCleanup.Kind.STREAMING
                val active = isProcessStorageProfile(context, profile.identity.id)
                val live = if (active && binder != null) {
                    try {
                        val (current, canRestart) = withContext(NzikDispatchers.UI) {
                            binder.player.currentMediaItem to (restartPlayer != null && binder.canRestartFromSettings)
                        }
                        if (action == CleanupAction.DOWNLOADS) {
                            ActiveDownloadCleanup.capture(context, profile.identity, current?.mediaId)
                                ?.let { ConfirmedStorageTarget.ActiveDownloads(it, canRestart) }
                        } else {
                            ActiveStreamingCleanup.capture(
                                context, profile.identity, binder.streamingCleanupCache,
                                current?.normalizedSongId, includeReading = true,
                            )
                                ?.let { ConfirmedStorageTarget.ActiveStreaming(it) }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("DataStorageCleanup").w(error, "Live cleanup could not verify the Media3 target")
                        null
                    }
                } else null
                if (active) live
                else DatabaseRestoreJournal.withProfileStorageMutation(context) {
                    InactiveDownloadCleanup.capture(context, profile.identity, kind)?.let { ConfirmedStorageTarget.InactiveMedia(it) }
                }
            } else {
                DatabaseRestoreJournal.withProfileStorageMutation(context) {
                    val live = action in setOf(CleanupAction.IMAGES, CleanupAction.NETWORK, CleanupAction.DIAGNOSTIC_LOGS) &&
                        isProcessStorageProfile(context, profile.identity.id)
                    if (live && action == CleanupAction.IMAGES) {
                        ImageCacheFactory.captureCleanupState { revision ->
                            captureFiles(context, profile.identity, action, allowActive = true)?.let { files ->
                                ConfirmedStorageTarget.LiveFiles(files, revision)
                            }
                        }
                    } else if (action == CleanupAction.NETWORK) {
                        captureFiles(context, profile.identity, action, presenceOnly = true)
                            ?.let { ConfirmedStorageTarget.LiveFiles(it) }
                    } else {
                        captureFiles(context, profile.identity, action, allowActive = live)?.let { files ->
                            if (live) ConfirmedStorageTarget.LiveFiles(files) else ConfirmedStorageTarget.FileSet(files)
                        }
                    }
                }
            }
        }
        val executable = target?.takeIf { it.files.isNotEmpty() }
        val hasProtectedDownloads = target is ConfirmedStorageTarget.ActiveDownloads &&
            !target.includesPlaying && target.target.hasProtectedEntries
        CleanupPlanItem(
            profile, action, executable,
            when {
                hasProtectedDownloads -> R.string.storage_cleanup_download_playing
                target == null && action in setOf(CleanupAction.STREAMING, CleanupAction.DOWNLOADS) -> R.string.storage_cleanup_active_files
                target == null -> R.string.storage_cleanup_unverified
                executable == null && action in setOf(CleanupAction.STREAMING, CleanupAction.DOWNLOADS) &&
                    action.category() in profile.fileCategories -> R.string.storage_cleanup_unverified
                executable == null -> R.string.storage_cleanup_no_files
                else -> null
            },
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("DataStorageCleanup").w(error, "Could not confirm the profile cleanup target")
        CleanupPlanItem(profile, action, null, R.string.storage_cleanup_unverified)
    }
}

/** Captures the storage that will be displayed in the confirmation. */
@UnstableApi
internal suspend fun captureStorageCleanupTargets(
    context: Context,
    profiles: List<ProfileStorageUsage>,
    actions: Set<CleanupAction>,
    global: Boolean,
    binder: PlayerServiceModern.Binder?,
    restartPlayer: SettingsPlayerRestart?,
): List<CleanupPlanItem> {
    val confirmed = profiles.flatMap { profile ->
        actions.mapNotNull { category ->
            if (category == CleanupAction.THEMES) return@mapNotNull null
            if (category == CleanupAction.LYRICS) {
                return@mapNotNull withContext(NzikDispatchers.DATA) {
                    try {
                        captureFetchedLyrics(context, profile.identity)?.let {
                            CleanupPlanItem(profile, category, ConfirmedStorageTarget.Lyrics(it))
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("DataStorageCleanup").w(error, "Could not verify fetched lyrics")
                        CleanupPlanItem(profile, category, null, R.string.storage_cleanup_unverified)
                    }
                }
            }
            val candidate = inspectCleanup(context, profile, category, binder) ?: return@mapNotNull null
            if (candidate.blockedReason != null) candidate else captureCleanup(context, profile, category, binder, restartPlayer)
        }
    }
    val sharedActions = if (global) {
        actions.intersect(setOf(CleanupAction.TEMPORARY_FILES, CleanupAction.THEMES))
    } else emptySet()
    val installation = sharedActions.mapNotNull { category ->
        withContext(NzikDispatchers.DATA) {
            DatabaseRestoreJournal.withProfileStorageMutation(context) {
                runCatching { captureFiles(context, null, category) }.fold(
                    onSuccess = { files -> files?.let { ConfirmedStorageTarget.FileSet(it) }
                        ?.takeIf { it.files.isNotEmpty() }?.let { CleanupPlanItem(null, category, it) } },
                    onFailure = { error ->
                        Timber.tag("DataStorageCleanup").w(error, "Could not confirm installation cleanup")
                        CleanupPlanItem(null, category, null, R.string.storage_cleanup_unverified)
                    },
                )
            }
        }
    }
    return confirmed + installation
}

/** Executes the captured targets on the data dispatcher and returns results in their original order. */
@UnstableApi
internal suspend fun executeStorageCleanupTargets(
    context: Context,
    targets: List<CleanupPlanItem>,
    planTargets: List<CleanupPlanItem>,
    binder: PlayerServiceModern.Binder?,
    restartPlayer: SettingsPlayerRestart?,
): List<CleanupResult> {
    val pairedMediaResults = mutableMapOf<InactiveDownloadCleanup.Target, CleanupResult>()
    val activeMediaResults = mutableMapOf<ProfileStorageIdentity, Pair<CleanupResult?, CleanupResult?>>()
    return targets.map { item ->
        try {
            val inactive = item.target as? ConfirmedStorageTarget.InactiveMedia
            inactive?.let { pairedMediaResults[it.target] }?.let { return@map it }
            val owner = item.profile?.identity
            if (owner != null && profileStorageIdentity(context, owner.id) != owner) {
                return@map CleanupResult.TARGET_CHANGED
            }
            if (owner != null && hasUnpublishedCleanupCopy(context, owner, item.action)) {
                return@map CleanupResult.SKIPPED
            }
            when (val target = item.target) {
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
                is ConfirmedStorageTarget.InactiveMedia -> DatabaseRestoreJournal.withProfileStorageMutation(context) {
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
                is ConfirmedStorageTarget.ActiveStreaming, is ConfirmedStorageTarget.ActiveDownloads -> {
                    val activeOwner = checkNotNull(owner)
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
                    (if (target is ConfirmedStorageTarget.ActiveStreaming) streaming else downloads)
                        ?: CleanupResult.SKIPPED
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("DataStorageCleanup").w(error, "Could not clean the confirmed profile storage")
            CleanupResult.FAILED
        }
    }
}
