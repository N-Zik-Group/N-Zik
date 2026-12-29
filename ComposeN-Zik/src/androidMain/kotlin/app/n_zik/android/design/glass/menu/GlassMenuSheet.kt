package app.n_zik.android.design.glass.menu

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.first
import app.n_zik.android.design.glass.dialog.GlassDialogWindow
import app.n_zik.android.design.glass.overlay.GlassOverlayPaintScope
import app.n_zik.android.design.glass.overlay.LocalGlassOverlayPaintScope
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.menu.sheet.CenteredMenuSheetDragHandle
import app.n_zik.android.design.menu.sheet.ContentMenuSheetDragHandle
import app.n_zik.android.design.menu.sheet.LocalMenuSheetHandleActions
import app.n_zik.android.design.menu.sheet.MenuSheetHandleActions
import app.n_zik.android.design.menu.sheet.straightBottomMenuShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.topUiRoundnessShape

/** Retains the sheet's anchors and drag handling inside the shared glass window. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassMenuSheet(
    showSheet: Boolean,
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    expandOnShow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) = SharedGlassMenuSheet(
    showSheet, onDismissRequest, sheetState, partiallyExpanded = true,
    expandOnShow = expandOnShow, useContentHandleActions = true, content = content,
)

/** Also hosts short form sheets, reserving their IME insets inside the modal viewport. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharedGlassMenuSheet(
    showSheet: Boolean,
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    partiallyExpanded: Boolean = false,
    scrimColor: Color = Color.Unspecified,
    maxSheetHeight: Dp = Dp.Unspecified,
    maxHeightFraction: Float? = null,
    modifier: Modifier = Modifier,
    shape: Shape = topUiRoundnessShape(),
    dragHandle: @Composable (() -> Unit)? = null,
    contentWindowInsets: @Composable () -> WindowInsets = { WindowInsets(0) },
    expandOnShow: Boolean = false,
    useContentHandleActions: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetShape = remember(shape) { straightBottomMenuShape(shape) }
    val lifecycle = remember { MenuSheetLifecycle(showSheet) }
    val scrimMotion = remember { Animatable(0f) }
    val currentDismiss = rememberUpdatedState(onDismissRequest)
    val currentShowSheet = rememberUpdatedState(showSheet)
    LaunchedEffect(showSheet) {
        if (showSheet) {
            lifecycle.dismissRequested = false
            lifecycle.awaitingShow = true
            lifecycle.composing = true
        }
    }
    if (!lifecycle.composing && !showSheet) return

    GlassDialogWindow(
        useSharedHost = true,
        onDismissRequest = { lifecycle.dismissRequested = true },
        properties = DialogProperties(),
        edgeToEdge = true,
        area = GlassArea.Menus,
        scrimVisible = sheetState.targetValue != SheetValue.Hidden ||
            (lifecycle.awaitingShow && showSheet && !lifecycle.dismissRequested),
        scrimColor = scrimColor,
        scrimAnimation = scrimMotion,
    ) {
        lifecycle.BindSheet(showSheet, currentShowSheet, currentDismiss, sheetState, expandOnShow, scrimMotion)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        ).windowInsetsPadding(contentWindowInsets())) {
            val heightCap = maxHeightFraction?.let { maxHeight * it.coerceIn(0f, 1f) } ?: maxSheetHeight
            BottomSheetScaffold(
                modifier = modifier.fillMaxSize(),
                scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState),
                // A fully expanded short form must retain its content height as IME insets change.
                sheetPeekHeight = if (partiallyExpanded) maxHeight / 2 else 0.dp,
                sheetShape = sheetShape,
                sheetContainerColor = Color.Transparent,
                sheetContentColor = colorPalette().text,
                sheetShadowElevation = 0.dp,
                sheetTonalElevation = 0.dp,
                sheetDragHandle = if (heightCap.isSpecified || dragHandle == null) null
                    else { { CenteredMenuSheetDragHandle(dragHandle) } },
                containerColor = Color.Transparent,
                sheetContent = {
                    SheetContent(sheetState, lifecycle, useContentHandleActions, dragHandle, heightCap, content)
                },
            ) { }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MenuSheetLifecycle.BindSheet(
    showSheet: Boolean,
    currentShowSheet: State<Boolean>,
    currentDismiss: State<() -> Unit>,
    sheetState: SheetState,
    expandOnShow: Boolean,
    scrimMotion: Animatable<Float, AnimationVector1D>,
) {
    LaunchedEffect(showSheet, dismissRequested, sheetState) {
        if (showSheet && !dismissRequested) {
            // Shared overlays can be attached after the caller's frame. Wait for the
            // scaffold to measure an actual expanded anchor before starting its motion.
            snapshotFlow { sheetState.hasExpandedState }.first { it }
            awaitingShow = false
            if (expandOnShow) sheetState.expand() else sheetState.show()
        } else {
            sheetState.hide()
            // confirmValueChange may veto Hidden. Keep both the sheet and its scrim mounted.
            if (!sheetState.isVisible) {
                snapshotFlow { scrimMotion.value }.first { it == 0f }
                composing = false
                if (dismissRequested) currentDismiss.value()
            } else dismissRequested = false
        }
    }
    LaunchedEffect(sheetState) {
        var wasVisible = sheetState.isVisible
        snapshotFlow { sheetState.currentValue }.collect { value ->
            if (value != SheetValue.Hidden) wasVisible = true
            else if (wasVisible && currentShowSheet.value && !dismissRequested) dismissRequested = true
        }
    }
}

private class MenuSheetLifecycle(showSheet: Boolean) {
    var composing by mutableStateOf(showSheet)
    var dismissRequested by mutableStateOf(false)
    var awaitingShow by mutableStateOf(showSheet)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColumnScope.SheetContent(
    sheetState: SheetState,
    lifecycle: MenuSheetLifecycle,
    useContentHandleActions: Boolean,
    dragHandle: (@Composable () -> Unit)?,
    heightCap: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val paintScope = LocalGlassOverlayPaintScope.current
    val handleActions = paintScope?.let {
        MenuSheetHandleActions(
            it.id, sheetState,
            onDismiss = { lifecycle.dismissRequested = true },
            appliesToContentHandle = useContentHandleActions && dragHandle == null,
        )
    }
    CompositionLocalProvider(
        LocalMenuSheetHandleActions provides handleActions,
        LocalGlassOverlayPaintScope provides paintScope?.let {
            GlassOverlayPaintScope(it.host, it.id) {
                if (sheetState.currentValue == SheetValue.Expanded &&
                    sheetState.targetValue == SheetValue.Expanded
                ) it.alpha() else 0f
            }
        },
    ) {
        if (heightCap.isSpecified) {
            Column(Modifier.heightIn(max = heightCap)) {
                dragHandle?.let { ContentMenuSheetDragHandle(it) }
                content()
            }
        } else content()
    }
}
