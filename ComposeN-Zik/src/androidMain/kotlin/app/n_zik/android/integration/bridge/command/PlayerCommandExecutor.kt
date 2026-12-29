package app.n_zik.android.integration.bridge.command

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.playback.controls.addNext
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.playback.controls.enqueue
import app.n_zik.android.playback.controls.findMediaItemIndexById
import app.n_zik.android.data.settings.jumpPreviousKey
import app.n_zik.android.playback.utils.parsePreviousTrackThreshold
import app.n_zik.android.playback.utils.shouldRestartTrackOnPrevious
import app.n_zik.android.playback.controls.playNext
import app.n_zik.android.playback.controls.playPrevious
import app.n_zik.android.data.settings.playbackSpeedKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.audio.restoreGlobalVolume
import app.n_zik.android.bridge.AddPosition
import app.n_zik.android.bridge.AudioOutput
import app.n_zik.android.bridge.BridgeContract
import app.n_zik.android.bridge.BridgeErrorCode
import app.n_zik.android.integration.bridge.state.BridgeStateHub
import app.n_zik.android.bridge.state.DeltaMessage
import app.n_zik.android.bridge.state.ErrorMessage
import app.n_zik.android.integration.bridge.state.PlayerStateReader
import app.n_zik.android.bridge.state.RepeatModeDto
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.bridge.command.loadQueueSongsById

private const val TAG = "BridgeCommands"

/**
 * Main-thread access to the guarded player facade (`Binder.player`), re-read at every call
 * and never cached. `null` when no player service is bound.
 */
internal interface PlayerAccess {
    /** Runs [block] on the main thread with the current facade. */
    suspend fun <T> read(block: (Player?) -> T): T

    /** Runs [block] on the main thread with the current facade, then samples the player at once and publishes the result; no other sample interleaves between the two, and the hub revision is read before any other sample can publish. */
    suspend fun <T> applyAndSample(block: (Player?) -> T): Sampled<T>
}

/** Result of [PlayerAccess.applyAndSample]: [deltas] published by the sample, [revision] of the hub right after it. */
internal data class Sampled<T>(val result: T, val deltas: List<DeltaMessage>, val revision: Long)

/** Phone settings a command shares with the phone's own controls. */
internal interface PlayerSettings {
    /** `jumpPreviousKey`: below this position (s) "previous" goes to the previous track; `0` = always. */
    fun jumpPreviousSeconds(): Int

    /** `playbackSpeedKey`, written like the phone's speed menu. */
    fun saveSpeed(speed: Float)
}

/** Library lookup of the tracks a queue command loads. */
internal fun interface TrackResolver {
    /** Media items of [trackIds] in the same order, or `null` when one of them is not in the library. */
    suspend fun resolve(trackIds: List<String>): List<MediaItem>?
}

internal class PreferencePlayerSettings(context: Context) : PlayerSettings {
    private val appContext = context.applicationContext

    // Same reading as the phone's previous button: an empty value means "0"
    override fun jumpPreviousSeconds(): Int =
        parsePreviousTrackThreshold(appContext.preferences.getString(jumpPreviousKey, "3").orEmpty()) ?: 0

    override fun saveSpeed(speed: Float) {
        appContext.preferences.edit().putFloat(playbackSpeedKey, speed).apply()
    }
}

/** Resolves track ids against the phone's `Song` table, off the main thread. */
internal object DatabaseTrackResolver : TrackResolver {
    @OptIn(UnstableApi::class)
    override suspend fun resolve(trackIds: List<String>): List<MediaItem>? = withContext(NzikDispatchers.DATA) {
        val songs = loadQueueSongsById(trackIds)
        val items = ArrayList<MediaItem>(trackIds.size)
        for (id in trackIds) {
            val song = songs[id] ?: return@withContext null
            items += song.asMediaItem
        }
        items
    }
}

/** Remembers the last command that loaded a track; a player error within [BridgeContract.LATE_FAILURE_WINDOW_MS] is broadcast as a WS `error` carrying its `commandId` (contract §7.6), once. */
internal class LateFailureTracker(
    private val hub: BridgeStateHub,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Pending(val commandId: String?, val atMs: Long)

    private val lock = Any()
    private var pending: Pending? = null

    fun trackLoad(commandId: String?) {
        synchronized(lock) { pending = Pending(commandId, clock()) }
    }

    fun onPlayerError(reason: String) {
        val failed = synchronized(lock) {
            val current = pending ?: return
            pending = null
            current.takeIf { clock() - it.atMs <= BridgeContract.LATE_FAILURE_WINDOW_MS }
        } ?: return
        Timber.tag(TAG).w("Player error after a bridge command: $reason")
        hub.broadcast(ErrorMessage(BridgeErrorCode.PLAYER_REJECTED, "The track could not be played ($reason)", failed.commandId))
    }
}

/**
 * Applies the commands of contract §9 through the guarded player facade only (AD-10), one
 * at a time. A refusal known in advance is answered without touching the player: the facade
 * ignores blocked calls silently, so the Listen Together guest lock is read first. After
 * each command the player is sampled at once: the deltas published tell whether it changed
 * something; a playback still buffering counts as a change whose delta is still to come.
 */
@OptIn(UnstableApi::class)
internal class PlayerCommandExecutor(
    private val player: PlayerAccess,
    private val hub: BridgeStateHub,
    private val lateFailures: LateFailureTracker,
    private val settings: PlayerSettings,
    private val tracks: TrackResolver = DatabaseTrackResolver,
    /** Listen Together guest lock, read on the main thread at every command. */
    private val guestLocked: () -> Boolean,
    /** Audio output of `/player/output` (contract §8.5); without one, only `phone` is accepted. */
    private val outputs: AudioOutputSelector? = null,
) : BridgeCommandExecutor {

    private sealed interface Outcome {
        data class Refused(val result: Refusal) : Outcome

        /** [awaitingDelta]: the change shows later (buffering, asynchronous queue load). */
        data class Done(val awaitingDelta: Boolean = false) : Outcome
    }

    private enum class Refusal { UNAVAILABLE, REJECTED, MISMATCH }

    private val mutex = Mutex()

    override suspend fun execute(command: BridgeCommand): CommandResult = mutex.withLock {
        val action = command.action
        // Contract §9: the output never goes through the player, only through the output control
        if (action is PlayerAction.Output) {
            return@withLock selectOutput(action.output).also { Timber.tag(TAG).d("Output ${action.output} -> ${it::class.simpleName}") }
        }
        val trackIds = when (action) {
            is PlayerAction.QueuePlay -> action.trackIds
            is PlayerAction.QueueAdd -> action.trackIds.distinct()
            else -> null
        }
        var items = emptyList<MediaItem>()
        if (trackIds != null) {
            // Cheap refusals first, then the library lookup, before anything is applied
            val refusal = player.read { current -> precheck(current, action) }
            if (refusal != null) return@withLock refusal.toResult(hub.currentRevision)
            items = tracks.resolve(trackIds) ?: return@withLock CommandResult.NotFound
        }
        val (outcome, deltas, revision) = player.applyAndSample { current ->
            precheck(current, action)?.let { return@applyAndSample Outcome.Refused(it) }
            // precheck returned null: the facade is there
            current?.let { apply(it, command, items) } ?: Outcome.Refused(Refusal.UNAVAILABLE)
        }
        when (outcome) {
            is Outcome.Refused -> outcome.result.toResult(revision)
            is Outcome.Done -> when {
                deltas.isNotEmpty() -> CommandResult.Applied(changed = true, revision = revision)
                outcome.awaitingDelta -> CommandResult.Applied(changed = true, revision = revision + 1)
                else -> CommandResult.Applied(changed = false, revision = revision)
            }
        }.also { Timber.tag(TAG).d("${action::class.simpleName} -> ${it::class.simpleName}") }
    }

    private suspend fun selectOutput(output: AudioOutput): CommandResult =
        outputs?.select(output) ?: when (output) {
            AudioOutput.PHONE -> CommandResult.Applied(changed = false, revision = hub.currentRevision)
            AudioOutput.PC -> CommandResult.Rejected
        }

    private fun Refusal.toResult(revision: Long): CommandResult = when (this) {
        Refusal.UNAVAILABLE -> CommandResult.Unavailable
        Refusal.REJECTED -> CommandResult.Rejected
        Refusal.MISMATCH -> CommandResult.QueueMismatch(revision)
    }

    private fun precheck(current: Player?, action: PlayerAction): Refusal? = when {
        current == null -> Refusal.UNAVAILABLE
        action.guarded && guestLocked() -> Refusal.REJECTED
        else -> null
    }

    private fun apply(p: Player, command: BridgeCommand, items: List<MediaItem>): Outcome {
        val commandId = command.commandId
        return when (val action = command.action) {
            PlayerAction.Play -> play(p, commandId)
            PlayerAction.Pause -> {
                p.pause()
                Outcome.Done()
            }
            is PlayerAction.Seek -> seek(p, action)
            PlayerAction.Next -> {
                p.playNext()
                lateFailures.trackLoad(commandId)
                Outcome.Done(awaitingPlayback(p))
            }
            PlayerAction.Previous -> previous(p, commandId)
            is PlayerAction.Speed -> {
                // Pitch unchanged, and persisted like the phone's speed menu
                p.playbackParameters = PlaybackParameters(action.speed, p.playbackParameters.pitch)
                settings.saveSpeed(action.speed)
                Outcome.Done()
            }
            is PlayerAction.Repeat -> repeat(p, action)
            is PlayerAction.Shuffle -> {
                p.shuffleModeEnabled = action.enabled
                Outcome.Done()
            }
            is PlayerAction.QueueAction -> applyQueueAction(p, action, items, commandId)
            // Handled before the player is reached (see execute)
            is PlayerAction.Output -> Outcome.Done()
        }
    }

    private fun play(p: Player, commandId: String?): Outcome {
        val idle = p.playbackState == Player.STATE_IDLE
        if (idle) p.prepare()
        p.play()
        val awaiting = awaitingPlayback(p)
        // Loading (from idle) or buffering: a failure can still follow
        if (idle || awaiting) lateFailures.trackLoad(commandId)
        return Outcome.Done(awaiting)
    }

    private fun seek(p: Player, action: PlayerAction.Seek): Outcome {
        if (p.mediaItemCount == 0) return Outcome.Refused(Refusal.MISMATCH)
        val duration = p.duration
        val target = if (duration != C.TIME_UNSET && duration > 0) action.positionMs.coerceAtMost(duration) else action.positionMs
        p.seekTo(target)
        return Outcome.Done()
    }

    private fun repeat(p: Player, action: PlayerAction.Repeat): Outcome {
        p.repeatMode = when (action.mode) {
            RepeatModeDto.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeDto.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeDto.ALL -> Player.REPEAT_MODE_ALL
        }
        return Outcome.Done()
    }

    private fun removeFromQueue(p: Player, action: PlayerAction.QueueRemove, commandId: String?): Outcome {
        val window = PlayerStateReader.windowIndexOf(p, action.index, action.trackId)
            ?: return Outcome.Refused(Refusal.MISMATCH)
        val removesCurrent = window == p.currentMediaItemIndex
        p.removeMediaItem(window)
        if (removesCurrent && p.playWhenReady && p.mediaItemCount > 0) lateFailures.trackLoad(commandId)
        return Outcome.Done()
    }

    private fun moveInQueue(p: Player, action: PlayerAction.QueueMove): Outcome {
        // Decision 2026-09-30: a move is only defined in the natural order
        if (p.shuffleModeEnabled) return Outcome.Refused(Refusal.REJECTED)
        val from = PlayerStateReader.windowIndexOf(p, action.fromIndex, action.trackId)
        if (from == null || action.toIndex !in 0 until p.mediaItemCount) return Outcome.Refused(Refusal.MISMATCH)
        p.moveMediaItem(from, action.toIndex)
        return Outcome.Done()
    }

    private fun jumpInQueue(p: Player, action: PlayerAction.QueueJump, commandId: String?): Outcome {
        val window = PlayerStateReader.windowIndexOf(p, action.index, action.trackId)
            ?: return Outcome.Refused(Refusal.MISMATCH)
        p.seekTo(window, 0L)
        p.prepare()
        p.restoreGlobalVolume()
        p.playWhenReady = true
        lateFailures.trackLoad(commandId)
        return Outcome.Done(awaitingPlayback(p))
    }

    private fun previous(p: Player, commandId: String?): Outcome {
        // Same rule as the phone's previous button (Modern controls)
        val jumpSeconds = settings.jumpPreviousSeconds()
        return if (shouldRestartTrackOnPrevious(p.hasPreviousMediaItem(), p.currentPosition, jumpSeconds)) {
            p.seekTo(0)
            Outcome.Done()
        } else {
            p.playPrevious()
            lateFailures.trackLoad(commandId)
            Outcome.Done(awaitingPlayback(p))
        }
    }

    private fun applyQueueAction(
        p: Player,
        action: PlayerAction.QueueAction,
        items: List<MediaItem>,
        commandId: String?,
    ): Outcome = when (action) {
        is PlayerAction.QueuePlay -> {
            p.setMediaItems(items, action.startIndex, action.positionMs)
            p.prepare()
            p.restoreGlobalVolume()
            p.playWhenReady = true
            lateFailures.trackLoad(commandId)
            Outcome.Done(awaitingPlayback(p))
        }
        is PlayerAction.QueueAdd -> addToQueue(p, action.position, items, commandId)
        is PlayerAction.QueueRemove -> removeFromQueue(p, action, commandId)
        is PlayerAction.QueueMove -> moveInQueue(p, action)
        is PlayerAction.QueueJump -> jumpInQueue(p, action, commandId)
        PlayerAction.QueueClear -> {
            p.stop()
            p.clearMediaItems()
            Outcome.Done()
        }
    }

    /**
     * `/queue/add` through the phone's own helpers, without filters (decision 2026-09-30): a
     * track already queued is moved instead of duplicated, and a stopped player starts. At the
     * end of a running queue, a queued track (the current one included) is moved there, so
     * playback goes on; the others are enqueued in order.
     */
    private fun addToQueue(p: Player, position: AddPosition, items: List<MediaItem>, commandId: String?): Outcome {
        val stopped = p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED
        when (position) {
            AddPosition.NEXT -> p.addNext(items)
            AddPosition.END -> if (stopped) {
                p.enqueue(items)
            } else {
                items.forEach { item ->
                    val index = p.findMediaItemIndexById(item.mediaId)
                    if (index >= 0) p.moveMediaItem(index, p.mediaItemCount - 1) else p.enqueue(item)
                }
            }
        }
        if (stopped) lateFailures.trackLoad(commandId)
        // From a stopped player, `enqueue` loads the queue asynchronously: its delta comes later
        return Outcome.Done(awaitingDelta = (stopped && position == AddPosition.END) || awaitingPlayback(p))
    }

    /** Playback requested but not started yet (buffering): its `playbackChanged` is still to come. */
    private fun awaitingPlayback(p: Player): Boolean =
        p.playWhenReady && !p.isPlaying && p.mediaItemCount > 0 && p.playbackState == Player.STATE_BUFFERING
}
