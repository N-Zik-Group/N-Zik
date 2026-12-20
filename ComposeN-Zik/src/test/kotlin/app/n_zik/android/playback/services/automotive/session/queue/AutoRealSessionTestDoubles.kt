package app.n_zik.android.playback.services.automotive.session.queue

import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.Timeline
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

import app.n_zik.android.playback.services.automotive.session.callback.AutoSessionCallback

internal object AutoRealSessionTestDoubles {
    class ObservedCallback(private val delegate: AutoSessionCallback) : MediaLibrarySession.Callback by delegate {
        override fun onConnectAsync(session: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<MediaSession.ConnectionResult> =
            delegate.onConnectAsync(session, controller)

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> = delegate.onGetLibraryRoot(session, browser, params)

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = delegate.onGetItem(session, browser, mediaId)

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo,
            parentId: String, page: Int, pageSize: Int, params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            delegate.onGetChildren(session, browser, parentId, page, pageSize, params)

        override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo,
            query: String, params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> = delegate.onSearch(session, browser, query, params)

        override fun onGetSearchResult(session: MediaLibrarySession, browser: MediaSession.ControllerInfo,
            query: String, page: Int, pageSize: Int, params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            delegate.onGetSearchResult(session, browser, query, page, pageSize, params)

        override fun onSubscribe(session: MediaLibrarySession, browser: MediaSession.ControllerInfo,
            parentId: String, params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> = delegate.onSubscribe(session, browser, parentId, params)

        var selection: ListenableFuture<MediaSession.MediaItemsWithStartPosition>? = null
        val resumptions = mutableListOf<ListenableFuture<MediaSession.MediaItemsWithStartPosition>>()
        val queueChangeControllers = mutableListOf<String>()

        override fun onPlayerInteractionFinished(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            playerCommands: Player.Commands,
        ) {
            if (playerCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS)) queueChangeControllers += controller.packageName
        }

        override fun onSetMediaItems(session: MediaSession, controller: MediaSession.ControllerInfo,
            items: MutableList<MediaItem>, index: Int, positionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            delegate.onSetMediaItems(session, controller, items, index, positionMs).also { selection = it }

        override fun onAddMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = delegate.onAddMediaItems(session, controller, mediaItems)

        override fun onPlaybackResumption(session: MediaSession, controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            delegate.onPlaybackResumption(session, controller, isForPlayback).also { resumptions += it }
    }

    class RecordingPlayer : SimpleBasePlayer(Looper.getMainLooper()) {
        val trace = mutableListOf<String>()
        val setCalls = mutableListOf<String>()
        private var queueIds = emptyList<String>()
        private var state = State.Builder().setAvailableCommands(Player.Commands.Builder().addAll(
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM, Player.COMMAND_GET_TIMELINE,
            Player.COMMAND_GET_METADATA, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS,
            Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP, Player.COMMAND_RELEASE
        ).build()).build()

        init {
            addListener(object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) { trace += "timeline reason=$reason count=${timeline.windowCount}" }
                override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                    trace += "discontinuity reason=$reason ${old.positionMs}->${new.positionMs}"
                }
                override fun onMediaItemTransition(item: MediaItem?, reason: Int) { trace += "transition reason=$reason id=${item?.mediaId}" }
                override fun onPlayWhenReadyChanged(value: Boolean, reason: Int) { trace += "playWhenReady=$value reason=$reason" }
            })
        }

        override fun getState(): State = state
        override fun handleSetMediaItems(items: MutableList<MediaItem>, index: Int, positionMs: Long): ListenableFuture<*> {
            val call = "${items.map { it.mediaId }} index=$index position=$positionMs"
            setCalls += call
            trace += "set $call"
            queueIds = items.map { it.mediaId }
            // Distinct timeline UIDs deliberately model a player rebuilding its queue on every set.
            state = state.buildUpon().setPlaylist(items.map { MediaItemData.Builder(Any()).setMediaItem(it).build() })
                .setCurrentMediaItemIndex(if (index == C.INDEX_UNSET) 0 else index)
                .setContentPositionMs(if (positionMs == C.TIME_UNSET) 0 else positionMs).build()
            return Futures.immediateVoidFuture()
        }

        override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
            val updated = state.playlist.toMutableList()
            updated.addAll(index, mediaItems.map { MediaItemData.Builder(Any()).setMediaItem(it).build() })
            val selected = state.currentMediaItemIndex
            state = state.buildUpon().setPlaylist(updated)
                .setCurrentMediaItemIndex(if (index <= selected) selected + mediaItems.size else selected)
                .build()
            queueIds = updated.map { it.mediaItem.mediaId }
            return Futures.immediateVoidFuture()
        }

        override fun handleSetPlayWhenReady(value: Boolean): ListenableFuture<*> {
            trace += "play($value) queue=$queueIds"
            state = state.buildUpon().setPlayWhenReady(value, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).build()
            return Futures.immediateVoidFuture()
        }

        override fun handlePrepare(): ListenableFuture<*> {
            trace += "prepare"
            state = state.buildUpon().setPlaybackState(Player.STATE_READY).build()
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            trace += "stop"
            // Player.stop retains the playlist and position, and returns to IDLE.
            state = state.buildUpon().setPlaybackState(Player.STATE_IDLE).build()
            return Futures.immediateVoidFuture()
        }

        override fun handleRelease(): ListenableFuture<*> {
            trace += "release"
            return Futures.immediateVoidFuture()
        }
    }
}
