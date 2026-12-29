package app.n_zik.android.design.glass.menu

import kotlin.math.roundToInt

import android.graphics.Color.TRANSPARENT
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.flow.first

import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.dialog.LocalGlassLiveFrame
import app.n_zik.android.design.glass.dialog.NativeGlassOverlayCoverage
import app.n_zik.android.design.glass.dialog.canHostGlassMenuSheet
import app.n_zik.android.design.glass.dialog.rememberGlassModalLiveFrameIfEnabled
import app.n_zik.android.design.glass.feedback.GlassRippleProvider
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.GlassMaterialContainerColumn
import app.n_zik.android.design.glass.material.surfaces.LocalGlassInkDarkness
import app.n_zik.android.design.glass.material.surfaces.LocalSurfaceBackdropColor
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.surfaces.neutralForeground
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.overlay.GlassMenuHostState
import app.n_zik.android.design.glass.overlay.GlassOverlayPaintScope
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.overlay.LocalGlassOverlayBackdrop
import app.n_zik.android.design.glass.overlay.LocalGlassOverlayPaintScope
import app.n_zik.android.design.glass.overlay.currentGlassOverlayBackdrop
import app.n_zik.android.design.glass.overlay.glassOverlayPaint
import app.n_zik.android.design.glass.overlay.overlaysAbove
import app.n_zik.android.design.glass.overlay.visuallyCovered
import app.n_zik.android.design.glass.policy.FullGlassOpticsProgress
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassOpticalUnderlayCovered
import app.n_zik.android.design.glass.policy.LocalGlassOpticsEnabled
import app.n_zik.android.design.glass.policy.LocalGlassOpticsTransitionProgress
import app.n_zik.android.design.glass.policy.LocalGlassUnderlayCovered
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.menu.sheet.ContentMenuSheetDragHandle
import app.n_zik.android.design.menu.sheet.LocalMenuSheetHandleActions
import app.n_zik.android.design.menu.sheet.MenuSheetDragHandle
import app.n_zik.android.design.menu.sheet.MenuSheetHandleActions
import app.n_zik.android.design.menu.sheet.NativeMenuSheetDragHandle
import app.n_zik.android.design.menu.sheet.menuSheetHandleOverlayIdentity
import app.n_zik.android.design.menu.sheet.rememberNativeMenuSheetDismiss
import app.n_zik.android.design.menu.sheet.straightBottomMenuShape
import app.n_zik.android.design.styling.surfaceColor

/** Hosts menu content with straight lower corners in native and shared windows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomModalBottomSheet(
    showSheet: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true
    ),
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = BottomSheetDefaults.Elevation,
    scrimColor: Color = Color.Unspecified,
    dragHandle: @Composable (() -> Unit)? = {
        MenuSheetDragHandle()
    },
    contentWindowInsets: @Composable () -> WindowInsets = { WindowInsets.ime },
    useSharedHost: Boolean = true,
    expandOnShow: Boolean = false,
    maxHeightFraction: Float? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetShape = remember(shape) { straightBottomMenuShape(shape) }
    val useContentHandleActions = dragHandle == null
    // Resolve the owner before the sheet content moves into the shared overlay host.
    val sheetContainerColor =
        if (containerColor == Color.Transparent) containerColor else surfaceColor(containerColor)
    val glass = rememberGlassSettings()
    val glassSheet = glass.usesGlassMaterial(GlassArea.Menus) && containerColor != Color.Transparent
    val host = LocalGlassMenuHost.current
    val sameWindow = host?.dialogs?.windowRoot === LocalView.current.rootView
    if (useSharedHost && canHostGlassMenuSheet(glass, glassRenderer(glass),
            sameWindow && currentGlassOverlayBackdrop() != null)) {
        SharedGlassMenuSheet(
            showSheet = showSheet,
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            scrimColor = scrimColor,
            shape = sheetShape,
            partiallyExpanded = expandOnShow,
            expandOnShow = expandOnShow,
            maxHeightFraction = maxHeightFraction,
            contentWindowInsets = contentWindowInsets,
            useContentHandleActions = useContentHandleActions,
        ) {
            SharedSheetSurface(
                modifier, glass, glassSheet, sheetShape, sheetContainerColor, contentColor, dragHandle, content,
            )
        }
        return
    }
    var isComposing by remember { mutableStateOf(showSheet) }

    LaunchedEffect(showSheet) {
        if (showSheet) {
            isComposing = true
        } else {
            sheetState.hide()
            isComposing = false
        }
    }

    if (isComposing) {
        val overlayId = remember { Any() }
        NativeGlassOverlayCoverage(host, overlayId)
        // Native windows retain transparent glass children because they cannot sample the page.
        val nativeBackdrop = rememberCanvasBackdrop { if (!glassSheet) drawRect(sheetContainerColor) }
        val nativeScrim = nativeGlassSheetScrimColor(glass, scrimColor, BottomSheetDefaults.ScrimColor)
        val nativeUnderlay = effectiveSurfaceColor(surfaceBackdropColor(), Color.Transparent, nativeScrim)
        val foregroundFill = nativeSheetForegroundFill(glass, glassSheet, sheetContainerColor, tonalElevation)
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = sheetState,
            shape = sheetShape,
            containerColor = if (glassSheet) Color.Transparent else sheetContainerColor,
            contentColor = contentColor,
            tonalElevation = tonalElevation,
            scrimColor = nativeScrim,
            dragHandle = null,
            contentWindowInsets = { WindowInsets(0) },
        ) {
            if (expandOnShow) {
                LaunchedEffect(sheetState) {
                    snapshotFlow { sheetState.targetValue }.first { it != SheetValue.Hidden }
                    sheetState.expand()
                }
            }
            val surface = NativeSheetSurface(
                glass, glassSheet, sheetShape, containerColor, sheetContainerColor, nativeUnderlay, foregroundFill,
            )
            surface.NativeContent(
                host, overlayId, nativeBackdrop, sheetState, onDismissRequest, dragHandle,
                maxHeightFraction, contentWindowInsets, content,
            )
        }
    }
}

@Composable
private fun nativeSheetForegroundFill(
    glass: GlassSettings,
    glassSheet: Boolean,
    container: Color,
    tonalElevation: Dp,
): Color {
    val scheme = MaterialTheme.colorScheme
    val nativeFill = if (container == scheme.surface) scheme.surfaceColorAtElevation(tonalElevation) else container
    return if (glassSheet) glassFilmColor(glass.forArea(GlassArea.Menus), container) else nativeFill
}

@Composable
private fun SharedSheetSurface(
    modifier: Modifier,
    glass: GlassSettings,
    glassSheet: Boolean,
    sheetShape: Shape,
    sheetContainerColor: Color,
    contentColor: Color,
    dragHandle: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (glassSheet) GlassMaterialContainerColumn(modifier.fillMaxWidth().glassOverlayPaint(glass.forArea(GlassArea.Menus).film),
        materialSource = LocalGlassBackdrop.current,
        foregroundFill = glassFilmColor(glass.forArea(GlassArea.Menus), sheetContainerColor),
        material = { exported -> Modifier.glassMaterial(
            glass.forArea(GlassArea.Menus), sheetShape, menu = true, filmColor = sheetContainerColor,
            exportedBackdrop = exported,
        ) },
    ) {
        val foreground = if (contentColor.isSpecified) glassPaneForeground(contentColor, surfaceBackdropColor(),
            TextContrast, LocalGlassInkDarkness.current ?: glassSurfaceDarkness(glass)) else LocalContentColor.current
        CompositionLocalProvider(LocalContentColor provides foreground) {
            dragHandle?.let { ContentMenuSheetDragHandle(it) }
            content()
        }
    } else Column(modifier.fillMaxWidth()) {
        CompositionLocalProvider(
            LocalContentColor provides contentColor,
            LocalGlassContainerBackdrop provides LocalGlassBackdrop.current,
            LocalGlassMaterialSource provides LocalGlassBackdrop.current,
        ) {
            dragHandle?.let { ContentMenuSheetDragHandle(it) }
            content()
        }
    }
}

private class NativeSheetSurface(
    val glass: GlassSettings,
    val glassSheet: Boolean,
    val sheetShape: Shape,
    val containerColor: Color,
    val sheetContainerColor: Color,
    val nativeUnderlay: Color,
    val foregroundFill: Color,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NativeSheetSurface.NativeContent(
    host: GlassMenuHostState?,
    overlayId: Any,
    nativeBackdrop: Backdrop,
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    dragHandle: (@Composable () -> Unit)?,
    maxHeightFraction: Float?,
    contentWindowInsets: @Composable () -> WindowInsets,
    content: @Composable ColumnScope.() -> Unit,
) {
    CompositionLocalProvider(LocalGlassOverlayPaintScope provides host?.let {
        GlassOverlayPaintScope(it, overlayId) {
            if (sheetState.currentValue == SheetValue.Expanded && sheetState.targetValue == SheetValue.Expanded) 1f else 0f
        }
    }) {
        val contentHandleActions = if (dragHandle == null) {
            val dismissSheet = rememberNativeMenuSheetDismiss(sheetState, onDismissRequest)
            MenuSheetHandleActions(menuSheetHandleOverlayIdentity(), sheetState, dismissSheet)
        } else null
        Column(nativeModifier(maxHeightFraction).windowInsetsPadding(contentWindowInsets())) {
            NativeSystemBars(nativeUnderlay, foregroundFill)
            CompositionLocalProvider(
                LocalGlassOpticsEnabled provides true,
                LocalGlassOpticalUnderlayCovered provides (host != null && host.overlaysAbove(overlayId).isNotEmpty()),
                LocalGlassOpticsTransitionProgress provides FullGlassOpticsProgress,
                LocalGlassLiveFrame provides rememberGlassModalLiveFrameIfEnabled(covered = host != null && host.nativeOverlays.lastOrNull() !== overlayId),
                LocalGlassUnderlayCovered provides (host?.visuallyCovered(overlayId) == true),
                LocalGlassContainerBackdrop provides nativeBackdrop,
                LocalGlassMaterialSource provides nativeBackdrop,
                LocalGlassBackdrop provides null,
                LocalSurfaceBackdropColor provides nativeUnderlay,
                LocalGlassOverlayBackdrop provides null,
                LocalMenuSheetHandleActions provides contentHandleActions,
            ) {
                NativeSheetBody(sheetState, onDismissRequest, dragHandle, content)
            }
        }
    }
}

@Composable
private fun NativeSheetSurface.nativeModifier(maxHeightFraction: Float?): Modifier {
    // The native host translates its content after the caller's modifier.
    // Keep the material inside that translation and outside its content insets.
    val contentHeight = if (maxHeightFraction == null) Modifier else Modifier.layout { measurable, constraints ->
        val measured = if (constraints.hasBoundedHeight) {
            val maxHeight = (constraints.maxHeight * maxHeightFraction.coerceIn(0f, 1f)).roundToInt()
            measurable.measure(constraints.copy(maxHeight = maxHeight.coerceAtLeast(constraints.minHeight)))
        } else measurable.measure(constraints)
        layout(measured.width, measured.height) { measured.placeRelative(0, 0) }
    }
    return contentHeight.fillMaxWidth()
        .glassOverlayPaint(if (glassSheet) glass.forArea(GlassArea.Menus).film else sheetContainerColor.alpha).then(
        if (glassSheet) Modifier.glassMaterial(
            glass.forArea(GlassArea.Menus), sheetShape, separateWindow = true, menu = true,
            filmColor = sheetContainerColor,
        ) else if (containerColor != Color.Transparent) Modifier.glassAreaContour(glass, GlassArea.Menus, sheetShape)
        else Modifier,
    )
}

@Composable
private fun NativeSystemBars(nativeUnderlay: Color, foregroundFill: Color) {
    val view = LocalView.current
    (view.parent as? DialogWindowProvider)?.window?.let { window ->
        val hideStatusBar by rememberPreference(hideStatusBarKey, false)
        val lightNavigation = neutralForeground(effectiveSurfaceColor(nativeUnderlay, foregroundFill)) == Color.Black
        val lightStatus = neutralForeground(nativeUnderlay) == Color.Black
        DisposableEffect(window, lightNavigation, lightStatus, hideStatusBar) {

            val applyInsets = {
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                window.statusBarColor = TRANSPARENT
                window.navigationBarColor = TRANSPARENT

                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightNavigationBars = lightNavigation
                insetsController.isAppearanceLightStatusBars = lightStatus

                if (hideStatusBar) {
                    insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    insetsController.hide(WindowInsetsCompat.Type.statusBars())
                } else {
                    insetsController.show(WindowInsetsCompat.Type.statusBars())
                }
            }

            if (view.isAttachedToWindow) {
                applyInsets()
                view.post { applyInsets() }
            }

            val listener = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    applyInsets()
                    view.post { applyInsets() }
                }
                override fun onViewDetachedFromWindow(v: View) {}
            }
            view.addOnAttachStateChangeListener(listener)

            onDispose {
                view.removeOnAttachStateChangeListener(listener)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NativeSheetSurface.NativeSheetBody(
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    dragHandle: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    GlassRippleProvider(glass) {
        Column(Modifier.fillMaxWidth()) {
            if (containerColor != Color.Transparent) {
                val darkness = if (glassSheet) glassSurfaceDarkness(glass.forArea(GlassArea.Menus)) else null
                SurfaceForegroundContent(effectiveSurfaceColor(nativeUnderlay, foregroundFill), glassInkDarkness = darkness) {
                    dragHandle?.let { NativeMenuSheetDragHandle(sheetState, onDismissRequest, it) }
                    content()
                }
            } else {
                dragHandle?.let { NativeMenuSheetDragHandle(sheetState, onDismissRequest, it) }
                content()
            }
        }
    }
}

/** Material dimming remains user-controlled even when the renderer needs a native window. */
internal fun nativeGlassSheetScrimColor(settings: GlassSettings, scrimOverride: Color, native: Color): Color =
    if (scrimOverride.isSpecified) scrimOverride
    else if (settings.usesGlassMaterial(GlassArea.Menus)) Color.Black.copy(alpha = settings.menuDimming)
    else native
