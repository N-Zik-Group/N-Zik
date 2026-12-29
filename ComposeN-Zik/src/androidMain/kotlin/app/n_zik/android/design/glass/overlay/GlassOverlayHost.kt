package app.n_zik.android.design.glass.overlay

import kotlin.math.roundToInt
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.FullGlassOpticsProgress
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassOpticalUnderlayCovered
import app.n_zik.android.design.glass.policy.LocalGlassOpticsEnabled
import app.n_zik.android.design.glass.policy.LocalGlassOpticsTransitionProgress
import app.n_zik.android.design.glass.policy.LocalGlassUnderlayCovered
import app.n_zik.android.design.glass.artwork.GlassArtworkContent
import app.n_zik.android.design.glass.artwork.GlassArtworkTint
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCombinedBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.dialog.GlassDialogHostState
import app.n_zik.android.design.glass.dialog.LocalGlassLiveFrame
import app.n_zik.android.design.glass.dialog.glassScrimInput
import app.n_zik.android.design.glass.dialog.rememberGlassModalLiveFrameIfEnabled
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.glassResolutionScale
import app.n_zik.android.design.glass.material.backgrounds.rememberGlassDimmedBackdrop
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.menu.GLASS_MENU_CLOSE_DURATION_MS
import app.n_zik.android.design.glass.menu.GLASS_MENU_OPEN_DURATION_MS
import app.n_zik.android.design.glass.menu.GlassMenuCloseEasing
import app.n_zik.android.design.glass.menu.GlassMenuOpenEasing
import app.n_zik.android.design.glass.menu.GlassMenuPlacement
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.menu.glassMenuContentAlpha
import app.n_zik.android.design.glass.menu.glassMenuFrame
import app.n_zik.android.design.glass.menu.glassMenuReturnAnchor
import app.n_zik.android.design.glass.menu.glassMenuShape
import app.n_zik.android.design.glass.menu.glassMenuSourceAlpha
import app.n_zik.android.design.glass.menu.placeGlassMenu
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.design.styling.Dimensions

@Immutable
data class GlassMenuEntry(
    val id: Any,
    val anchor: Rect,
    val settings: GlassSettings,
    val onDismiss: () -> Unit,
    val content: @Composable ColumnScope.() -> Unit,
    val modifier: Modifier = Modifier,
    val visible: Boolean = true,
    val trigger: GlassMenuTriggerState? = null,
    val shape: Shape,
    val containerColor: Color? = null,
    val backdrop: Backdrop? = null,
    val locals: CompositionLocalContext? = null,
)

/** A dismissed entry stays mounted until its exit animation actually completes. */
class GlassMenuHostState {
    internal val visibility = GlassOverlayVisibility()
    var entry by mutableStateOf<GlassMenuEntry?>(null)
        private set
    var exitGeneration by mutableStateOf(0L)
        private set
    var backdrop by mutableStateOf<Backdrop?>(null)
    // Navigation-complete source for the sibling mini-player, excluding all player pixels.
    var miniPlayerBackdrop by mutableStateOf<Backdrop?>(null)
        internal set
    // Chrome samples the page; overlays sample the completed page plus its chrome.
    var overlayBackdrop by mutableStateOf<Backdrop?>(null)
    // The activity scene includes siblings outside navigation, notably the full/mini player.
    var sceneBackdrop by mutableStateOf<Backdrop?>(null)
    // Only a fully covering foreground may replace the activity scene (never a mini player).
    var foregroundBackdrop by mutableStateOf<Backdrop?>(null)
        internal set
    val modalBackdrop: Backdrop? get() = foregroundBackdrop ?: sceneBackdrop ?: overlayBackdrop ?: backdrop
    internal var artworkTint by mutableStateOf(GlassArtworkTint())
    private val standaloneSettingsPages = mutableSetOf<Any>()
    var standaloneSettings by mutableStateOf(false)
    val dialogs = GlassDialogHostState()
    internal val nativeOverlays = mutableStateListOf<Any>()
    val hasOverlays: Boolean get() = entry != null || dialogs.hasDialogs || nativeOverlays.isNotEmpty()

    /** Outgoing and incoming Glass settings pages can share the host during navigation. */
    internal fun registerStandaloneSettingsPage(): () -> Unit {
        val page = Any()
        standaloneSettingsPages.add(page)
        standaloneSettings = true
        return {
            standaloneSettingsPages.remove(page)
            standaloneSettings = standaloneSettingsPages.isNotEmpty()
        }
    }

    fun show(next: GlassMenuEntry) {
        val previous = entry
        if (previous != null && (previous.id != next.id || previous.trigger !== next.trigger)) {
            previous.trigger?.release(previous.id)
        }
        next.trigger?.claim(next.id)
        entry = next
    }

    fun hide(id: Any) {
        if (entry?.id == id && entry?.visible == true) {
            exitGeneration++
            entry = entry?.copy(visible = false)
        }
    }

    fun clear(id: Any, generation: Long = exitGeneration) {
        if (entry?.id == id && entry?.visible == false && generation == exitGeneration) remove(id)
    }

    /** Remove an entry immediately when its caller leaves this host. */
    fun remove(id: Any) {
        if (entry?.id == id) {
            entry?.trigger?.release(id)
            entry = null
        }
    }
}

val LocalGlassMenuHost = staticCompositionLocalOf<GlassMenuHostState?> { null }

internal class GlassDropdownBackdropOwner(
    val host: GlassMenuHostState,
    val id: Any,
    val underlying: Backdrop?,
) {
    fun resolve(completed: Backdrop?): Backdrop? =
        if (host.entry?.let { it.id == id && it.visible } == true) completed else underlying
}

internal val LocalGlassDropdownBackdropOwner = staticCompositionLocalOf<GlassDropdownBackdropOwner?> { null }

/** Same-window menus share trigger-directed motion across glass and native surfaces. */
@Composable
fun GlassOverlayHost(host: GlassMenuHostState) {
    val entry = host.entry ?: return
    CompositionLocalProvider(entry.locals ?: currentCompositionLocalContext) {
        CompositionLocalProvider(
            LocalGlassOpticsEnabled provides true,
            LocalGlassOpticsTransitionProgress provides FullGlassOpticsProgress,
            LocalGlassLiveFrame provides rememberGlassModalLiveFrameIfEnabled(covered = host.nativeOverlays.isNotEmpty()),
            LocalGlassUnderlayCovered provides host.visuallyCovered(entry.id),
            LocalGlassOpticalUnderlayCovered provides host.nativeOverlays.isNotEmpty(),
            LocalGlassOverlayPaintScope provides remember(host, entry.id) { GlassOverlayPaintScope(host, entry.id) },
        ) { GlassOverlayEntry(host, entry) }
    }
}

@Composable
private fun GlassOverlayEntry(host: GlassMenuHostState, entry: GlassMenuEntry) {
    val menuPaneTitle = stringResource(R.string.common_menu_label)
    val source = entry.backdrop ?: host.modalBackdrop
    val visibleMenu = rememberLayerBackdrop()
    val menuMaterial = rememberLayerBackdrop()
    val focus = remember(entry.id) { FocusRequester() }
    LaunchedEffect(entry.id) { focus.requestFocus() }
    val motion = isGlassMotionAllowed()
    val progress = remember(entry.id) { Animatable(if (motion) 0f else 1f) }
    val surfaces = rememberOverlaySurfaces(entry, source, visibleMenu, progress)
    val glassEnabled = surfaces.glassEnabled
    val nativeColor = surfaces.nativeColor
    val dimmingAlpha = surfaces.dimmingAlpha
    val dimmedSource = surfaces.dimmedSource
    val nativeMaterial = surfaces.nativeMaterial
    var menuSize by remember(entry.id) { mutableStateOf(IntSize.Zero) }
    var rootOffset by remember { mutableStateOf<IntOffset?>(null) }
    val ready = menuSize != IntSize.Zero && rootOffset != null
    OverlayAnimation(host, entry, progress, motion, ready)
    fun dismiss() {
        host.hide(entry.id)
        entry.onDismiss()
    }
    BackHandler(enabled = entry.visible) { dismiss() }
    Box(Modifier.fillMaxSize().focusRequester(focus)
        .focusProperties { onExit = { cancelFocusChange() } }.focusGroup()) {
        Box(Modifier.matchParentSize()
            .background(Color.Black.copy(alpha = dimmingAlpha))
            .glassScrimInput().clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
            onClick = { if (entry.visible) dismiss() },
        ).clearAndSetSemantics { })
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime))
                .onGloballyPositioned {
                    val position = it.positionInRoot()
                    rootOffset = IntOffset(position.x.roundToInt(), position.y.roundToInt())
                },
            // Frame bounds and absoluteOffset both use physical coordinates.
            contentAlignment = AbsoluteAlignment.TopLeft,
        ) {
            val density = LocalDensity.current
            val window = with(density) { IntSize(maxWidth.roundToPx(), maxHeight.roundToPx()) }
            val margin = with(density) { 48.dp.roundToPx() }
            val origin = rootOffset ?: IntOffset.Zero
            val localAnchor = entry.anchor.translate(-origin.x.toFloat(), -origin.y.toFloat())
            val returnAnchor = glassMenuReturnAnchor(entry).translate(-origin.x.toFloat(), -origin.y.toFloat())
            val sharedTrigger = entry.trigger != null
            val placement = overlayPlacement(entry, localAnchor, menuSize, window, margin)
            val target = Rect(
                placement.offset.x.toFloat(), placement.offset.y.toFloat(),
                (placement.offset.x + menuSize.width).toFloat(), (placement.offset.y + menuSize.height).toFloat(),
            )
            val fraction = menuFraction(motion, progress, entry.visible)
            val frame = glassMenuFrame(returnAnchor, target, fraction, window)
            SideEffect {
                // Do not hide the real button before both measurement and safe-area origin exist.
                // Otherwise the first overlay frame is misplaced by the status-bar inset.
                if (ready) entry.trigger?.updateMenuBounds(entry.id, frame.bounds.translate(origin.x.toFloat(), origin.y.toFloat()))
            }
            val shape = glassMenuShape(
                source = entry.trigger?.shape ?: entry.shape,
                target = entry.shape,
                sourceSize = returnAnchor.size,
                targetSize = target.size,
                progress = fraction,
                density = density,
            )
            val settings = entry.settings.copy(
                depth = (entry.settings.depth * (1f + .35f * frame.refractionPulse)).coerceAtMost(1f),
                amount = (entry.settings.amount * (1f + .35f * frame.refractionPulse)).coerceAtMost(1f),
            )
            val contentBackdrop = if (glassEnabled) menuMaterial else nativeMaterial
            CompositionLocalProvider(
                LocalGlassBackdrop provides dimmedSource,
                LocalGlassMaterialSource provides if (glassEnabled) dimmedSource else nativeMaterial,
                LocalGlassOverlayBackdrop provides surfaces.completedBackdrop,
                LocalGlassContainerBackdrop provides contentBackdrop,
                LocalGlassDropdownBackdropOwner provides remember(host, entry.id, source) {
                    GlassDropdownBackdropOwner(host, entry.id, source)
                },
            ) {
                val paneAlpha = overlayPaneAlpha(ready, sharedTrigger, fraction)
                key(entry.id) {
                    GlassMenuPane(
                        progress = fraction,
                        anchor = returnAnchor,
                        modifier = Modifier
                            .absoluteOffset { IntOffset(frame.bounds.left.roundToInt(), frame.bounds.top.roundToInt()) }
                            .graphicsLayer { alpha = paneAlpha }
                            .layerBackdrop(visibleMenu)
                            .glassOverlayPaint((if (glassEnabled) entry.settings.film else nativeColor.alpha) * paneAlpha)
                            .semantics { paneTitle = menuPaneTitle }
                            .interceptOverlayInput(entry)
                            .overlayPaneSurface(
                                entry, settings, glassEnabled, shape, fraction, menuMaterial, nativeColor,
                            ),
                        contentModifier = if (sharedTrigger) entry.modifier.heightIn(
                            max = with(density) {
                                maxOf(localAnchor.top, window.height - localAnchor.bottom)
                                    .coerceIn(0f, window.height.toFloat()).toDp()
                            },
                        ) else entry.modifier,
                        pivot = placement.pivot,
                        onFinalSize = { menuSize = it },
                        content = {
                            OverlayContent(
                                entry, settings, glassEnabled, contentBackdrop,
                                fraction, nativeColor, dimmingAlpha,
                            )
                        },
                    )
                    OverlaySource(entry, ready, fraction, returnAnchor, frame.bounds)
                }
            }
        }
    }
}

@Composable
private fun OverlayAnimation(
    host: GlassMenuHostState,
    entry: GlassMenuEntry,
    progress: Animatable<Float, AnimationVector1D>,
    motion: Boolean,
    ready: Boolean,
) {
    val generation = host.exitGeneration
    LaunchedEffect(entry.id, entry.visible, generation, motion, ready) {
        if (!ready && entry.visible) return@LaunchedEffect
        if (!motion) progress.snapTo(if (entry.visible) 1f else 0f)
        else progress.animateTo(
            if (entry.visible) 1f else 0f,
            tween(
                if (entry.visible) GLASS_MENU_OPEN_DURATION_MS else GLASS_MENU_CLOSE_DURATION_MS,
                easing = if (entry.visible) GlassMenuOpenEasing else GlassMenuCloseEasing,
            ),
        )
        if (!entry.visible) host.clear(entry.id, generation)
    }
}

@Composable
private fun overlayPlacement(
    entry: GlassMenuEntry,
    localAnchor: Rect,
    menuSize: IntSize,
    window: IntSize,
    margin: Int,
): GlassMenuPlacement {
    val density = LocalDensity.current
    val sharedTrigger = entry.trigger != null
    val navigationPosition = NavigationBarPosition.current()
    val railWidth = with(density) { Dimensions.navigationRailWidth.toPx() }
    val isLeftRailTrigger = sharedTrigger && navigationPosition == NavigationBarPosition.Left &&
        localAnchor.right <= railWidth
    val isRightRailTrigger = sharedTrigger && navigationPosition == NavigationBarPosition.Right &&
        localAnchor.left >= window.width - railWidth
    val railOffset = localAnchor.width.roundToInt() + with(density) { 4.dp.roundToPx() }
    val direction = LocalLayoutDirection.current
    return placeGlassMenu(
        localAnchor, menuSize, window, margin, direction, sharedTrigger,
        anchorFraction = if (isLeftRailTrigger || isRightRailTrigger) {
            railAnchorFraction(isLeftRailTrigger, direction)
        } else entry.trigger?.menuAnchorFraction ?: 1f,
        anchorOffsetX = when {
            isLeftRailTrigger -> railOffset
            isRightRailTrigger -> -railOffset
            else -> 0
        },
    )
}

private fun Modifier.interceptOverlayInput(entry: GlassMenuEntry): Modifier {
    return pointerInput(entry.id) {
        // Keep taps in the pane's padding away from the outside-dismiss sibling.
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Final)
        }
    }
    .then(if (entry.visible) Modifier else Modifier.clearAndSetSemantics { }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
            }
        })
}

@Composable
private fun Modifier.overlayPaneSurface(
    entry: GlassMenuEntry,
    settings: GlassSettings,
    glassEnabled: Boolean,
    shape: Shape,
    fraction: Float,
    menuMaterial: LayerBackdrop,
    nativeColor: Color,
): Modifier {
    val sharedTrigger = entry.trigger != null
    return then(if (glassEnabled) Modifier.glassMaterial(
        settings, shape, menu = true, highlightAlpha = .3f, excludeBottomRim = false,
        filmColor = entry.containerColor,
        menuFilmProgress = if (sharedTrigger) fraction else 1f,
        blurRadiusDp = settings.blur * if (sharedTrigger) .5f + .5f * fraction else 1f,
        backdropScale = if (sharedTrigger) lerp(.4f, glassResolutionScale(settings.blur), fraction) else null,
        exportedBackdrop = menuMaterial,
    ) else Modifier.clip(shape)
        .background(nativeColor)
        .glassAreaContour(settings, GlassArea.Dropdowns, shape))
}

@Composable
private fun ColumnScope.OverlayContent(
    entry: GlassMenuEntry,
    settings: GlassSettings,
    glassEnabled: Boolean,
    material: Backdrop,
    fraction: Float,
    nativeColor: Color,
    dimmingAlpha: Float,
) {
    // The pane exports before its foreground. Descendant badges see
    // that visible plate without redirecting the pane to its own export.
    CompositionLocalProvider(LocalGlassMaterialSource provides
        material) {
        val column = this
        val fill = if (glassEnabled) glassFilmColor(settings, entry.containerColor,
            progress = if (entry.trigger != null) fraction else 1f) else nativeColor
        val surface = effectiveSurfaceColor(surfaceBackdropColor(), fill,
            Color.Black.copy(alpha = dimmingAlpha))
        GlassArtworkContent(settings, glassEnabled, surface) { entry.content(column) }
    }
}

/** The glyph follows its pane from the exact source center without being clipped by its growing rim. */
@Composable
internal fun GlassMenuSource(progress: Float, anchor: Rect, frame: Rect = anchor, content: @Composable () -> Unit) {
    val opacity = glassMenuSourceAlpha(progress)
    if (opacity == 0f) return
    val density = LocalDensity.current
    Box(
        Modifier.absoluteOffset {
            IntOffset((frame.center.x - anchor.width / 2).roundToInt(), (frame.center.y - anchor.height / 2).roundToInt())
        }
            .size(with(density) { anchor.width.toDp() }, with(density) { anchor.height.toDp() })
            .graphicsLayer { alpha = opacity }
            .clearAndSetSemantics { }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Material intrinsic sizing and scrolling remain fixed while only the surrounding pane morphs. */
@Composable
internal fun GlassMenuPane(
    progress: Float,
    anchor: Rect,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    pivot: TransformOrigin = TransformOrigin.Center,
    onFinalSize: (IntSize) -> Unit = {},
    triggerContent: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            // Match AndroidX Material3 Menu.kt's Column modifier order (Apache-2.0).
            Column(
                contentModifier.onSizeChanged(onFinalSize)
                    .padding(vertical = 8.dp)
                    .width(IntrinsicSize.Max)
                    .verticalScroll(rememberScrollState())
                    .graphicsLayer { alpha = glassMenuContentAlpha(progress) },
                content = content,
            )
            if (triggerContent != null) {
                Box(
                    Modifier.graphicsLayer { alpha = glassMenuSourceAlpha(progress) }
                        .clearAndSetSemantics { },
                    contentAlignment = Alignment.Center,
                ) { triggerContent() }
            }
        },
    ) { measurables, constraints ->
        val contentPlaceable = measurables.first().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val triggerPlaceable = measurables.getOrNull(1)?.measure(Constraints.fixed(
            anchor.width.roundToInt().coerceAtLeast(1), anchor.height.roundToInt().coerceAtLeast(1),
        ))
        val target = Rect(0f, 0f, contentPlaceable.width.toFloat(), contentPlaceable.height.toFloat())
        val frame = glassMenuFrame(anchor, target, progress)
        val width = constraints.constrainWidth(frame.bounds.width.roundToInt())
        val height = constraints.constrainHeight(frame.bounds.height.roundToInt())
        layout(width, height) {
            contentPlaceable.place(
                ((width - contentPlaceable.width) * pivot.pivotFractionX).roundToInt(),
                ((height - contentPlaceable.height) * pivot.pivotFractionY).roundToInt(),
            )
            triggerPlaceable?.place((width - triggerPlaceable.width) / 2, (height - triggerPlaceable.height) / 2)
        }
    }
}

internal fun overlayPaneAlpha(ready: Boolean, sharedTrigger: Boolean, fraction: Float): Float = when {
    !ready -> 0f
    sharedTrigger -> 1f
    else -> (fraction * 5f).coerceIn(0f, 1f)
}

internal fun railAnchorFraction(leftRail: Boolean, direction: LayoutDirection): Float =
    if (leftRail == (direction == LayoutDirection.Ltr)) 0f else 1f

@Composable
private fun rememberOverlaySurfaces(
    entry: GlassMenuEntry,
    source: Backdrop?,
    visibleMenu: LayerBackdrop,
    progress: Animatable<Float, AnimationVector1D>,
): OverlaySurfaces {
    val glassEnabled = entry.settings.usesGlassMaterial(GlassArea.Dropdowns)
    val nativeColor = entry.containerColor ?: MenuDefaults.containerColor
    // Native child controls sample only the theme fill, never their own visible menu capture.
    val nativeMaterial = rememberCanvasBackdrop { drawRect(nativeColor) }
    val dimmingAlpha = if (glassEnabled) entry.settings.menuDimming * progress.value.coerceIn(0f, 1f) else 0f
    val dimmedSource = rememberGlassDimmedBackdrop(source, dimmingAlpha)
    val completedBackdrop = if (dimmedSource != null) rememberCombinedBackdrop(dimmedSource, visibleMenu) else visibleMenu
    return OverlaySurfaces(glassEnabled, nativeColor, nativeMaterial, dimmingAlpha, dimmedSource, completedBackdrop)
}

private class OverlaySurfaces(
    val glassEnabled: Boolean,
    val nativeColor: Color,
    val nativeMaterial: Backdrop,
    val dimmingAlpha: Float,
    val dimmedSource: Backdrop?,
    val completedBackdrop: Backdrop,
)

@Composable
private fun OverlaySource(
    entry: GlassMenuEntry,
    ready: Boolean,
    fraction: Float,
    returnAnchor: Rect,
    bounds: Rect,
) {
    if (ready) entry.trigger?.content?.let { sourceContent ->
        GlassMenuSource(fraction, returnAnchor, bounds, sourceContent)
    }
}

private fun menuFraction(motion: Boolean, progress: Animatable<Float, AnimationVector1D>, visible: Boolean): Float {
    return if (motion) progress.value else if (visible) 1f else 0f
}
