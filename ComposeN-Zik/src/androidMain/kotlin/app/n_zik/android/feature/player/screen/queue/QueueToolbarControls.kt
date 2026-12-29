package app.n_zik.android.feature.player.screen.queue

import android.annotation.SuppressLint
import androidx.annotation.OptIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.TabToolBar
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.toolbar.ConfirmDialog
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.DynamicColor
import app.n_zik.android.app.navigation.tabs.toolbar.Icon
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.data.settings.queueLoopTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.collection.scroll.smoothScrollToTop
import app.n_zik.android.design.icons.discoverButtonIconRes
import app.n_zik.android.design.icons.shuffleButtonIconRes
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.design.toggles.NzikCheckbox
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.playback.controls.DisposableListener
import app.n_zik.android.playback.controls.shuffleQueue
import app.n_zik.android.playback.services.PlayerServiceModern

@SuppressLint("ComposableNaming")
@Composable
fun Discover(
    isDiscoverClickable: Boolean,
    onDiscoverClick: () -> Unit
): MenuIcon = object: MenuIcon, Descriptive, DynamicColor {
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.queue_discover_title )
    override val iconId: Int get() = discoverButtonIconRes(isFirstColor)
    override val messageId: Int = R.string.queue_discover_description
    override val menuLongClick: () -> Unit get() = this::onLongClick

    // Active state of this button
    override var isFirstColor: Boolean by rememberPreference(discoverKey, false)
    override val menuToggleState: Boolean get() = isFirstColor

    private val guestLocked = rememberListenTogetherGuestLock()
    override val isEnabled: Boolean
        get() = isDiscoverClickable && !guestLocked

    override val color: Color
        @Composable
        get() = if (isEnabled) super<DynamicColor>.color else colorPalette().textDisabled

    override fun onShortClick() {
        if (isEnabled) onDiscoverClick()
    }
}

class Repeat private constructor(
    private val typeState: MutableState<QueueLoopType>,
    private val guestLocked: Boolean
): MenuIcon, Descriptive {

    companion object {
        @JvmStatic
        @Composable
        fun init(): Repeat = Repeat(
            rememberPreference( queueLoopTypeKey, QueueLoopType.Default ),
            rememberListenTogetherGuestLock()
        )
    }

    var type: QueueLoopType
        get() = typeState.value
        private set(value) {
            typeState.value = value
        }

    override val iconId: Int = -1   // Unused
    override val messageId: Int = R.string.player_action_repeat
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )
    override val menuStateDescription: String
        @Composable get() = stringResource(type.labelRes)
    override val icon: Painter
        @Composable
        get() = painterResource( type.iconId )

    override val isEnabled: Boolean
        get() = !guestLocked

    @Composable
    override fun ToolBarButton() {
        val description = menuStateDescription
        TabToolBar.Icon(
            icon,
            color,
            TabToolBar.TOOLBAR_ICON_SIZE,
            isEnabled,
            Modifier.semantics { stateDescription = description },
            contentDescription = menuIconTitle,
            onClick = this::onShortClick,
        )
    }

    override fun onShortClick() {
        if (!isEnabled) return
        type = type.next()
    }
}

@SuppressLint("ComposableNaming")
@Composable
fun ShuffleQueue(
    player: Player,
    lazyGridState: LazyGridState,
    coroutineScope: CoroutineScope,
    itemSelector: ItemSelector<Any>,
    selectedWindowUids: () -> Set<Any> = { itemSelector.toSet() },
): MenuIcon {
    val canShuffleQueue = remember(player) { mutableStateOf(player.mediaItemCount > 1) }
    player.DisposableListener {
        object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                canShuffleQueue.value = timeline.windowCount > 1
            }
        }
    }
    return object : MenuIcon, Descriptive {
        private val serviceBinder = LocalPlayerServiceBinder.current
        override val iconId: Int get() = shuffleButtonIconRes(serviceBinder)
        override val messageId: Int = R.string.player_action_shuffle
        override val menuIconTitle: String
            @Composable
            get() = stringResource(messageId)

        private val guestLocked by rememberUpdatedState(rememberListenTogetherGuestLock())
        override val isEnabled: Boolean
            get() = !guestLocked && if (itemSelector.isActive) selectedWindowUids().size > 1 else canShuffleQueue.value

        override fun onShortClick() {
            if (!isEnabled) return
            try {
                if (itemSelector.isActive) {
                    val selectedIndices = selectedQueueIndices(player.currentTimeline, selectedWindowUids())
                    if (selectedIndices.size < 2) return
                    val shuffled = selectedIndices.shuffled()
                    val desiredOrder = if (shuffled == selectedIndices) shuffled.drop(1) + shuffled.first() else shuffled
                    shuffleQueueSelection(selectedIndices, desiredOrder, player::moveMediaItem)
                    Toaster.s(R.string.player_queue_shuffled_count_format, formatArgs = *arrayOf(selectedIndices.size))
                } else if (!player.shuffleQueue()) {
                    return
                }
            } catch (e: Exception) {
                Timber.tag("ShuffleQueue").e(e, "Failed to shuffle queue")
                Toaster.e(R.string.player_no_song_found)
                return
            }
            serviceBinder?.triggerShuffleOkFlash()
            coroutineScope.launch { lazyGridState.smoothScrollToTop() }
        }
    }
}

@OptIn(UnstableApi::class)
internal fun selectedQueueIndices(timeline: Timeline, selectedWindowUids: Set<Any>): List<Int> {
    val window = Timeline.Window()
    return (0 until timeline.windowCount).filter { index ->
        timeline.getWindow(index, window).uid in selectedWindowUids
    }
}

@OptIn(UnstableApi::class)
private fun Timeline.queueWindowUids(): Set<Any> {
    val window = Timeline.Window()
    return (0 until windowCount).mapTo(LinkedHashSet(windowCount)) { getWindow(it, window).uid }
}

internal data class QueueRemoval(val uids: Set<Any>, val wholeQueue: Boolean) {
    fun matchingIndices(timeline: Timeline): List<Int>? {
        if (uids.isEmpty() || wholeQueue && timeline.windowCount != uids.size) return null
        return selectedQueueIndices(timeline, uids).takeIf { it.size == uids.size }
    }
}

@Composable
private fun rememberRemovalTimeline(player: Player): State<Timeline> {
    val observedTimeline = remember(player) { mutableStateOf(player.currentTimeline) }
    player.DisposableListener {
        object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                observedTimeline.value = timeline
            }
        }
    }
    return observedTimeline
}

internal fun shuffleQueueSelection(
    selectedIndices: List<Int>,
    desiredOrder: List<Int>,
    moveMediaItem: (Int, Int) -> Unit,
) {
    val currentOrder = selectedIndices.toMutableList()
    val slotByItem = HashMap<Int, Int>(selectedIndices.size)
    selectedIndices.forEachIndexed { index, item -> slotByItem[item] = index }
    desiredOrder.forEachIndexed { slot, item ->
        val sourceSlot = slotByItem[item] ?: throw IndexOutOfBoundsException("Unknown selected index $item")
        if (slot != sourceSlot) {
            val from = selectedIndices[sourceSlot]
            val to = selectedIndices[slot]
            moveMediaItem(from, to)
            // The two moves swap selected slots while preserving intervening queue positions.
            if (from > to + 1) moveMediaItem(to + 1, from)
            slotByItem[currentOrder[slot]] = sourceSlot
            slotByItem[item] = slot
            currentOrder[sourceSlot] = currentOrder[slot]
            currentOrder[slot] = item
        }
    }
}

@SuppressLint("ComposableNaming")
@OptIn(UnstableApi::class)
@Composable
internal fun DeleteFromQueue(
    player: Player,
    itemSelector: ItemSelector<Any>,
    selectedWindowUids: () -> Set<Any>,
): MenuIcon = object: MenuIcon, Descriptive, ConfirmDialog {
    override val confirmationTitle: String
        @Composable get() = stringResource(R.string.player_queue_action_remove)
    override val confirmationAction: String
        @Composable get() = stringResource(R.string.common_action_remove)

    override val iconId: Int = R.drawable.trash
    override val messageId: Int = R.string.player_queue_action_remove
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )
    override val dialogTitle: String
        @Composable
        get() {
            val selected = pendingRemoval
            return if (selected != null && !selected.wholeQueue)
                stringResource(R.string.player_queue_remove_selected_confirmation_format, selected.uids.size)
            else
                stringResource( R.string.player_queue_clear_confirmation )
        }

    private val guestLocked by rememberUpdatedState(rememberListenTogetherGuestLock())
    private val binder = LocalPlayerServiceBinder.current
    private val timeline by rememberRemovalTimeline(player)
    override val isEnabled: Boolean
        get() = !guestLocked && !timeline.isEmpty &&
            (!itemSelector.isActive || selectedWindowUids().isNotEmpty())

    private var pendingRemoval by remember(player) { mutableStateOf<QueueRemoval?>(null) }
    private var finishSelection by remember { mutableStateOf<(() -> Unit)?>(null) }
    override var isActive: Boolean by remember { mutableStateOf(false) }

    override fun onShortClick() {
        if (!isEnabled) return
        val liveTimeline = player.currentTimeline
        val wholeQueue = !itemSelector.isActive
        val removal = QueueRemoval(
            if (wholeQueue) liveTimeline.queueWindowUids() else selectedWindowUids().toSet(),
            wholeQueue,
        )
        if (removal.matchingIndices(liveTimeline) == null) {
            Toaster.w(R.string.player_queue_removal_stale)
            return
        }
        pendingRemoval = removal
        finishSelection = itemSelector.captureSelectionCompletion()
        isActive = true
    }

    override fun onConfirm() {
        if (!isActive || guestLocked) return
        val removal = pendingRemoval ?: return
        val complete = finishSelection
        onDismiss()
        pendingRemoval = null
        performQueueRemoval(player, removal, binder, complete)
    }
}

@OptIn(UnstableApi::class)
private fun performQueueRemoval(
    player: Player,
    removal: QueueRemoval,
    binder: PlayerServiceModern.Binder?,
    complete: (() -> Unit)?,
) {
    try {
        val indices = removal.matchingIndices(player.currentTimeline)
        if (indices == null) {
            Toaster.w(R.string.player_queue_removal_stale)
            return
        }
        if (removal.wholeQueue) {
            binder?.onExplicitQueueClear()
            clearConfirmedQueue(player, removal)
        } else {
            removeConfirmedSelection(player, removal, indices, complete)
        }
    } catch (e: Exception) {
        Timber.tag("Queue").e(e, "Failed to delete from queue")
        Toaster.e(R.string.player_queue_removal_failed)
    }
}

@OptIn(UnstableApi::class)
private fun clearConfirmedQueue(player: Player, removal: QueueRemoval) {
    player.stop()
    if (removal.matchingIndices(player.currentTimeline) == null) {
        Toaster.w(R.string.player_queue_removal_stale)
        return
    }
    player.clearMediaItems()
    if (!player.currentTimeline.isEmpty) {
        Toaster.e(R.string.player_queue_removal_failed)
        return
    }
    Toaster.s(R.string.common_delete_success)
}

@OptIn(UnstableApi::class)
private fun removeConfirmedSelection(
    player: Player,
    removal: QueueRemoval,
    indices: List<Int>,
    complete: (() -> Unit)?,
) {
    val window = Timeline.Window()
    for (index in indices.asReversed()) {
        val liveTimeline = player.currentTimeline
        if (index >= liveTimeline.windowCount || liveTimeline.getWindow(index, window).uid !in removal.uids) {
            Toaster.w(R.string.player_queue_removal_stale)
            return
        }
        player.removeMediaItem(index)
    }
    if (selectedQueueIndices(player.currentTimeline, removal.uids).isNotEmpty()) {
        Toaster.e(R.string.player_queue_removal_failed)
        return
    }
    Toaster.s(R.string.player_queue_deleted_item_format, formatArgs = *arrayOf(indices.size.toString()))
    complete?.invoke()
}
@Composable
internal fun QueueSelectionCheckbox(windowUid: Any, itemSelector: ItemSelector<Any>) {
    if (itemSelector.isActive) {
        val label = stringResource(R.string.common_action_select)
        NzikCheckbox(
            checked = windowUid in itemSelector,
            onCheckedChange = { if (itemSelector.isActive) itemSelector.toggle(windowUid) { it } },
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

@SuppressLint("ComposableNaming")
@Composable
fun QueueArrow(
    onShortClick: () -> Unit
): Icon = object: MenuIcon {
    override val iconId: Int = R.drawable.chevron_down
    override val menuIconTitle: String
        @Composable get() = stringResource(R.string.common_action_close)

    override fun onShortClick() = onShortClick()
}
