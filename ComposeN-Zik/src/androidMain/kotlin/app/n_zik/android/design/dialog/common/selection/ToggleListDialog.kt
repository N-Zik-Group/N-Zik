package app.n_zik.android.design.dialog.common.selection

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import sh.calvin.reorderable.rememberReorderableLazyListState

import app.n_zik.android.R
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.glass.dialog.GlassDialogIconButton as IconButton
import app.n_zik.android.design.glass.dialog.glassDialogButtonBackground
import app.n_zik.android.design.menu.dropdown.DropdownMenuItemFeedback
import app.n_zik.android.design.menu.dropdown.GlassDropdownMenu
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

data class ToggleItem(
    val id: String,
    val iconRes: Int,
    val label: String,
    val preferenceKey: String,
    val defaultValue: Boolean,
    val description: String? = null
)

/** Checkbox list keyed by unique [ToggleItem.id], with optional reordering and unlocked-row actions. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ToggleListDialog(
    items: List<ToggleItem>,
    modifier: Modifier = Modifier,
    lazyListState: LazyListState = rememberLazyListState(),
    onMove: ((fromKey: String, toKey: String) -> Unit)? = null,
    contentHeight: Dp = 480.dp,
    enforceMinOneChecked: Boolean = false,
    maxChecked: Int = Int.MAX_VALUE,
    pinnedItemCount: Int = 0,
    lockedCheckedIds: Set<String> = emptySet(),
    unavailableIds: Set<String> = emptySet(),
    checkedStatesOverride: List<Boolean>? = null,
    onCheckedChange: ((Int, Boolean) -> Unit)? = null,
    onRowAction: ((Int) -> Unit)? = null,
    isRowActionEnabled: (Int) -> Boolean = { true },
    extraFooterButton: DialogButton? = null,
    onReset: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null,
    onConfirm: (() -> Unit)? = null,
    frameTitle: String? = null,
    onDismiss: (() -> Unit)? = null,
    tabContentAlpha: (() -> Float)? = null,
    tabContent: (@Composable () -> Unit)? = null,
    pinnedTrailingItemCount: Int = 0,
    bodyHeader: @Composable ColumnScope.() -> Unit = {},
) {
    val nestedTarget = LocalSettingsTargets.current?.nestedTarget
    val nestedItemId = nestedTarget?.nestedDestination?.itemId
    val itemIds = items.map { it.id }
    val movableIds = itemIds.drop(pinnedItemCount.coerceAtLeast(0))
        .dropLast(pinnedTrailingItemCount.coerceAtLeast(0)).filterNot(unavailableIds::contains)
    val reorderableState = rememberToggleReordering(lazyListState, onMove, movableIds)
    val nestedIndex = itemIds.indexOf(nestedItemId)
    var nestedScrollComplete by remember(nestedTarget, lazyListState) { mutableStateOf(false) }
    LaunchedEffect(nestedTarget, nestedIndex, lazyListState) {
        if (!nestedScrollComplete && nestedIndex >= 0) {
            lazyListState.scrollToItem(nestedIndex)
            nestedScrollComplete = true
        }
    }
    val selection = ToggleSelection(
        checked = toggleCheckedStates(items, checkedStatesOverride, unavailableIds, lockedCheckedIds),
        useLocalState = checkedStatesOverride != null,
        enforceMinOneChecked = enforceMinOneChecked,
        maxChecked = maxChecked,
        lockedCheckedIds = lockedCheckedIds,
        unavailableIds = unavailableIds,
        onCheckedChange = onCheckedChange,
        onRowAction = onRowAction,
        isRowActionEnabled = isRowActionEnabled,
    )
    val hasButtons =
        onReset != null || onCancel != null || onConfirm != null || extraFooterButton != null

    val list: @Composable (Modifier) -> Unit = { listModifier ->
        LazyColumn(
            modifier = listModifier
                .fillMaxWidth()
                .clipToBounds()
                .testTag("toggleListDialogList"),
            contentPadding = PaddingValues(vertical = 12.dp),
            state = lazyListState
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> item.id }
            ) { index, item ->
                ToggleListEntry(
                    index, item, selection, movableIds, reorderableState, onMove,
                    targetId = if (item.id == nestedItemId) nestedTarget.id else null,
                )
            }
        }
    }
    val body: @Composable ColumnScope.() -> Unit = {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .then(if (tabContentAlpha == null) Modifier.heightIn(max = contentHeight) else Modifier.height(contentHeight))
                .clipToBounds()
                .testTag("toggleListDialogContent")
        ) {
            bodyHeader()
            if (tabContentAlpha == null) {
                list(Modifier.weight(1f, fill = false))
            } else {
                Box(
                    Modifier.fillMaxWidth().weight(1f)
                        .clipToBounds()
                        .graphicsLayer { alpha = tabContentAlpha() }
                        .testTag("toggleListDialogTabContent"),
                ) {
                    if (tabContent != null) tabContent() else list(Modifier.matchParentSize())
                }
            }
        }
    }
    val footer: (@Composable ColumnScope.() -> Unit)? = if (hasButtons) {
        { ToggleListFooter(extraFooterButton, onReset, onCancel, onConfirm, checkedStatesOverride != null) }
    } else null

    if (onDismiss != null) {
        DialogFrame(
            onDismiss = onDismiss,
            title = frameTitle,
            footer = footer,
            bodyPadding = PaddingValues(horizontal = 24.dp, vertical = 0.dp),
            content = body
        )
    } else {
        Column(modifier = modifier.fillMaxWidth().height(contentHeight)) {
            Box(Modifier.weight(1f, fill = false)) { Column(content = body) }
            footer?.let {
                Spacer(Modifier.height(8.dp))
                it()
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun rememberToggleReordering(
    lazyListState: LazyListState,
    onMove: ((String, String) -> Unit)?,
    movableIds: List<String>,
): ReorderableLazyListState? = if (onMove != null) {
    rememberReorderableLazyListState(lazyListState) { from, to ->
        val fromKey = from.key
        val toKey = to.key
        if (fromKey is String && toKey is String && fromKey in movableIds && toKey in movableIds) {
            onMove(fromKey, toKey)
        }
    }
} else null

@Composable
private fun toggleCheckedStates(
    items: List<ToggleItem>,
    checkedStatesOverride: List<Boolean>?,
    unavailableIds: Set<String>,
    lockedCheckedIds: Set<String>,
): List<Boolean> {
    return checkedStatesOverride?.let { override ->
        items.mapIndexed { index, item ->
            item.id !in unavailableIds && (item.id in lockedCheckedIds || override[index])
        }
    } ?: items.map { item ->
        if (item.id in unavailableIds) false
        else if (item.id in lockedCheckedIds) true
        else key(item.id) {
            val isChecked by rememberPreference(item.preferenceKey, item.defaultValue)
            isChecked
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LazyItemScope.ToggleListEntry(
    index: Int,
    item: ToggleItem,
    selection: ToggleSelection,
    movableIds: List<String>,
    reorderableState: ReorderableLazyListState?,
    onMove: ((String, String) -> Unit)?,
    targetId: String?,
) {
    val position = movableIds.indexOf(item.id)
    if (reorderableState == null || onMove == null || position < 0) {
        selection.Choice(index, item, targetId)
        return
    }
    fun moveTo(target: String) {
        if (!reorderableState.isAnyItemDragging) onMove(item.id, target)
    }
    ReorderableItem(reorderableState, key = item.id) { isDragging ->
        selection.Choice(
            index, item, targetId,
            showReorder = true,
            isDragging = isDragging,
            dragModifier = Modifier.draggableHandle(),
            onMoveUp = movableIds.getOrNull(position - 1)?.let { target -> { moveTo(target) } },
            onMoveDown = movableIds.getOrNull(position + 1)?.let { target -> { moveTo(target) } },
        )
    }
}

private class ToggleSelection(
    private val checked: List<Boolean>,
    private val useLocalState: Boolean,
    private val enforceMinOneChecked: Boolean,
    private val maxChecked: Int,
    private val lockedCheckedIds: Set<String>,
    private val unavailableIds: Set<String>,
    private val onCheckedChange: ((Int, Boolean) -> Unit)?,
    private val onRowAction: ((Int) -> Unit)?,
    private val isRowActionEnabled: (Int) -> Boolean,
) {
    private val checkedCount = checked.count { it }

    private fun canToggle(isChecked: Boolean, isLocked: Boolean, isAvailable: Boolean): Boolean {
        val isLastChecked = enforceMinOneChecked && isChecked && checkedCount <= 1
        val isMaxReached = !isChecked && checkedCount >= maxChecked
        return isAvailable && !isLocked && !isLastChecked && !isMaxReached
    }

    @Composable
    fun Choice(
        index: Int,
        item: ToggleItem,
        targetId: String?,
        showReorder: Boolean = false,
        isDragging: Boolean = false,
        dragModifier: Modifier = Modifier,
        onMoveUp: (() -> Unit)? = null,
        onMoveDown: (() -> Unit)? = null,
    ) {
        val isLocked = item.id in lockedCheckedIds
        val isAvailable = item.id !in unavailableIds
        val isChecked = checked[index]
        ToggleRow(
            modifier = Modifier.testTag("toggleListDialogItem.$index")
                .then(if (targetId != null) Modifier.settingsSearchTarget(targetId) else Modifier),
            icon = item.iconRes,
            label = item.label,
            isChecked = isChecked,
            preferenceKey = item.preferenceKey,
            showReorder = showReorder,
            isDragging = isDragging,
            dragModifier = dragModifier,
            onMoveUp = onMoveUp,
            onMoveDown = onMoveDown,
            description = item.description,
            enabled = canToggle(isChecked, isLocked, isAvailable),
            useLocalState = useLocalState,
            onCheckedChange = if (onCheckedChange != null) { { onCheckedChange(index, it) } } else null,
            onRowAction = if (onRowAction != null && !isLocked && (showReorder || isAvailable) && isRowActionEnabled(index)) {
                { onRowAction(index) }
            } else null,
        )
    }
}

@Composable
private fun ToggleListFooter(
    extraFooterButton: DialogButton?,
    onReset: (() -> Unit)?,
    onCancel: (() -> Unit)?,
    onConfirm: (() -> Unit)?,
    useLocalState: Boolean,
) {
    ButtonRow(
        buttons = buildList {
            extraFooterButton?.let { add(it) }
            onReset?.let { reset ->
                add(
                    DialogButton(
                        text = stringResource(R.string.common_action_reset),
                        onClick = reset
                    )
                )
            }
            onCancel?.let { cancel ->
                add(
                    DialogButton(
                        text = stringResource(if (useLocalState || onConfirm != null) R.string.common_action_cancel else R.string.common_action_close),
                        onClick = cancel,
                        danger = true
                    )
                )
            }
            onConfirm?.let { confirm ->
                add(
                    DialogButton(
                        text = stringResource(R.string.common_action_apply),
                        onClick = confirm,
                        primary = true
                    )
                )
            }
        }
    )
}

@Composable
private fun ToggleRow(
    icon: Int,
    label: String,
    isChecked: Boolean,
    preferenceKey: String,
    showReorder: Boolean,
    isDragging: Boolean,
    dragModifier: Modifier,
    description: String? = null,
    enabled: Boolean = true,
    useLocalState: Boolean = false,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onRowAction: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val rowInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .heightIn(min = 35.dp)
            .clip(uiRoundnessShape())
            .indication(rowInteraction, LocalIndication.current)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .toggleable(
                    value = isChecked,
                    interactionSource = rowInteraction,
                    indication = null,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = { checked ->
                        if (useLocalState) {
                            onCheckedChange?.invoke(checked)
                        } else {
                            ctx.preferences.edit().putBoolean(preferenceKey, checked).apply()
                        }
                    }
                )
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (enabled) colorPalette().accent else colorPalette().textDisabled,
                modifier = Modifier.size(22.dp)
            )

            Column(
                modifier = Modifier.weight(1f)
            ) {
                BasicText(
                    text = label,
                    maxLines = 1,
                    style = typography().xs.semiBold.copy(
                        color = if (isDragging) colorPalette().accent
                               else if (enabled) colorPalette().text
                               else colorPalette().textDisabled
                    ),
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
                if (description != null) {
                    BasicText(
                        text = description,
                        maxLines = 1,
                        style = typography().xxs.copy(
                            color = colorPalette().textDisabled
                        ),
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            }

            Icon(
                painter = painterResource(if (isChecked) R.drawable.checked_filled else R.drawable.unchecked_outline),
                contentDescription = null,
                tint = if (!enabled) colorPalette().textDisabled else if (isChecked) colorPalette().accent else colorPalette().textDisabled,
                modifier = Modifier.size(20.dp)
            )
        }

        if (onRowAction != null) {
            IconButton(
                foregroundFilm = surfaceColor(colorPalette().background2),
                onClick = { onRowAction() },
                modifier = Modifier
                    .size(24.dp)
                    .padding(4.dp)
                    .glassDialogButtonBackground(
                        backgroundColor = Color.Transparent,
                        shape = uiRoundnessShape(),
                        filmColor = surfaceColor(colorPalette().background2)
                    )
            ) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.common_action_delete),
                    tint = colorPalette().textDisabled,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        if (showReorder) {
            ToggleRowReorderHandle(label, isDragging, dragModifier, onMoveUp, onMoveDown)
        }
    }
}

@Composable
private fun ToggleRowReorderHandle(
    label: String,
    isDragging: Boolean,
    dragModifier: Modifier,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val handleLabel = stringResource(R.string.common_reorder_item_button, label)
    val hasMoveActions = onMoveUp != null || onMoveDown != null

    Box(
        modifier = Modifier.size(24.dp).then(dragModifier).then(
            if (hasMoveActions) Modifier
                .semantics { contentDescription = handleLabel }
                .clickable(
                    interactionSource = null,
                    indication = shapedPressIndication(uiRoundnessShape()),
                    role = Role.Button,
                ) { menuOpen = true }
            else Modifier,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.reorder),
            contentDescription = null,
            tint = if (isDragging) colorPalette().accent else colorPalette().textSecondary,
            modifier = Modifier.size(16.dp),
        )
        GlassDropdownMenu(
            expanded = menuOpen && hasMoveActions,
            onDismissRequest = { menuOpen = false },
            shape = uiRoundnessShape(),
            containerColor = surfaceColor(colorPalette().background2),
        ) {
            if (onMoveUp != null) {
                ReorderMenuItem(stringResource(R.string.common_reorder_move_up)) {
                    menuOpen = false
                    onMoveUp()
                }
            }
            if (onMoveDown != null) {
                ReorderMenuItem(stringResource(R.string.common_reorder_move_down)) {
                    menuOpen = false
                    onMoveDown()
                }
            }
        }
    }
}

@Composable
private fun ReorderMenuItem(label: String, onClick: () -> Unit) {
    DropdownMenuItemFeedback { feedback, source ->
        DropdownMenuItem(
            text = { Text(label, color = colorPalette().text) },
            onClick = onClick,
            modifier = feedback,
            interactionSource = source,
        )
    }
}
