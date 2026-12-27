package app.n_zik.android.playback.services.automotive.session.queue

import android.os.Handler
import android.os.Looper
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor

import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.innertube.Innertube

/** Keeps request ownership through Media3's application of an asynchronous callback result. */
@UnstableApi
internal class AutoQueueApplicationOwner(private val onOwnershipChanged: () -> Unit = {}) {
    internal class Request(private val searchGeneration: Long? = null) {
        val isSearch: Boolean get() = searchGeneration != null
        var valid = true
            get() = field && (!isSearch || searchGeneration == Innertube.searchSessionGeneration.value)
        var applied = false
        var playbackAllowed = true
        var data: ListenableFuture<*>? = null
    }

    var applicationLooper: Looper = Looper.getMainLooper()
        private set

    private var observedPlayer: Player? = null
    private val timelineListener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Phone/library callers use the binder's guest facade rather than the session facade.
            // A new playlist from that route retires any older asynchronous replacement too.
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && completion.get() == null) invalidate()
        }
    }

    fun release() {
        (observedPlayer as? ListenTogetherGuestGuardPlayer)?.onTransportIntent = null
        observedPlayer?.removeListener(timelineListener)
        observedPlayer = null
        invalidate()
    }

    private val completion = ThreadLocal<Request?>()
    private var current: Request? = null

    @Synchronized fun begin(voiceSearch: Boolean = false): Request {
        current?.valid = false
        val generation = if (voiceSearch) Innertube.searchSessionGeneration.value else null
        return Request(generation).also { current = it }
    }

    @Synchronized fun invalidatePendingSearch(): Boolean {
        val request = current ?: return false
        if (!request.isSearch || request.applied) return false
        invalidate()
        return true
    }

    @Synchronized fun invalidate() {
        current?.valid = false
        current = null
        onOwnershipChanged()
    }

    @Synchronized fun pending(request: Request): Boolean {
        val data = request.data
        if (data?.isDone == true) {
            try { Futures.getDone(data) }
            catch (_: ExecutionException) { request.valid = false }
            catch (_: CancellationException) { request.valid = false }
        }
        return current === request && request.valid && !request.applied
    }

    @Synchronized fun requestPlayback(request: Request) {
        if (current === request && request.valid) request.playbackAllowed = true
    }

    @Synchronized private fun suspendPlayback() {
        current?.playbackAllowed = false
    }

    private fun transportIntent(play: Boolean) {
        // An owned Media3 completion is applying an older intent, not a new user command.
        if (completion.get() != null) return
        if (play) current?.let(::requestPlayback) else suspendPlayback()
    }

    private fun playbackAllowed(): Boolean = completion.get()?.let {
        synchronized(this) { it.valid && current === it && it.playbackAllowed }
    } ?: true

    private fun allowed(): Boolean = completion.get()?.let { synchronized(this) { it.valid && current === it } } ?: true

    private fun setAllowed(): Boolean {
        val request = completion.get() ?: run { invalidate(); return true }
        return synchronized(this) {
            if (!request.valid || current !== request || request.applied) false
            else { request.applied = true; onOwnershipChanged(); true }
        }
    }

    fun <T> future(delegate: ListenableFuture<T>, request: Request, looper: Looper): ListenableFuture<T> {
        synchronized(this) { request.data = delegate }
        // Failed data cannot ever be applied. Retire it synchronously, before another Play
        // can join it; successful data keeps ownership until actual framework application.
        delegate.addListener({
            try {
                val result = Futures.getDone(delegate)
                if (result is androidx.media3.session.MediaSession.MediaItemsWithStartPosition && result.mediaItems.isEmpty()) {
                    synchronized(this) { request.valid = false }
                }
            }
            catch (_: ExecutionException) { synchronized(this) { request.valid = false } }
            catch (_: CancellationException) { synchronized(this) { request.valid = false } }
            onOwnershipChanged()
        }, MoreExecutors.directExecutor())
        val handler = Handler(looper)
        return object : ListenableFuture<T> by delegate {
            override fun addListener(listener: Runnable, executor: Executor) {
                delegate.addListener({
                    val apply = Runnable {
                        if (delegate.isCancelled) synchronized(this@AutoQueueApplicationOwner) { request.valid = false }
                        // Enter on the application looper so Media3's postOrRun transform stays within this request.
                        val previous = completion.get()
                        completion.set(request)
                        try { executor.execute(listener) }
                        finally { if (previous == null) completion.remove() else completion.set(previous) }
                    }
                    if (Looper.myLooper() === looper) apply.run() else handler.post(apply)
                }, MoreExecutors.directExecutor())
            }
        }
    }

    fun wrap(
        player: Player,
        onSessionTransport: () -> Unit = {},
        appendLimit: () -> Int = { Int.MAX_VALUE },
    ): Player {
        (observedPlayer as? ListenTogetherGuestGuardPlayer)?.onTransportIntent = null
        observedPlayer?.removeListener(timelineListener)
        observedPlayer = player
        val sharedGuard = player as? ListenTogetherGuestGuardPlayer
        // Attach before returning the session facade. Only this wired guard bypasses
        // pre-guard recording below: blocked guest operations must never count as intent.
        sharedGuard?.onTransportIntent = ::transportIntent
        player.addListener(timelineListener)
        applicationLooper = player.applicationLooper
        return object : ForwardingPlayer(player) {
            override fun setMediaItem(item: MediaItem) { if (setAllowed()) super.setMediaItem(item) }
            override fun setMediaItem(item: MediaItem, positionMs: Long) { if (setAllowed()) super.setMediaItem(item, positionMs) }
            override fun setMediaItem(item: MediaItem, resetPosition: Boolean) { if (setAllowed()) super.setMediaItem(item, resetPosition) }
            override fun setMediaItems(items: MutableList<MediaItem>) { if (setAllowed()) super.setMediaItems(items) }
            override fun setMediaItems(items: MutableList<MediaItem>, resetPosition: Boolean) { if (setAllowed()) super.setMediaItems(items, resetPosition) }
            override fun setMediaItems(items: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) {
                if (setAllowed()) super.setMediaItems(items, startIndex, startPositionMs)
            }
            override fun addMediaItems(mediaItems: List<MediaItem>) {
                mediaItems.withinAppendLimit()?.let { super.addMediaItems(it) }
            }
            override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) {
                mediaItems.withinAppendLimit()?.let { super.addMediaItems(index, it) }
            }
            private fun List<MediaItem>.withinAppendLimit(): List<MediaItem>? {
                val limit = appendLimit()
                if (limit == Int.MAX_VALUE) return this
                val available = (limit - player.mediaItemCount).coerceAtLeast(0)
                return when {
                    available == 0 -> null
                    size <= available -> this
                    else -> subList(0, available)
                }
            }
            override fun prepare() { if (playbackAllowed()) super.prepare() }
            // The route switch itself pauses the inner player. Only fresh controller commands
            // supersede its resume, including a Pause that emits no new playWhenReady event.
            private fun sessionIntent(play: Boolean) {
                if (completion.get() == null) onSessionTransport()
                if (sharedGuard == null) transportIntent(play)
            }

            override fun play() {
                sessionIntent(true)
                if (playbackAllowed()) super.play()
            }
            override fun pause() { sessionIntent(false); super.pause() }
            override fun stop() { sessionIntent(false); super.stop() }
            override fun setPlayWhenReady(value: Boolean) {
                sessionIntent(value)
                if (playbackAllowed()) super.setPlayWhenReady(value)
            }
            override fun seekToDefaultPosition() { if (allowed()) super.seekToDefaultPosition() }
            override fun seekToDefaultPosition(index: Int) { if (allowed()) super.seekToDefaultPosition(index) }
        }
    }
}
