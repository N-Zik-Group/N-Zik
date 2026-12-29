@file:JvmName("PlayerGlassActionsKt")
@file:JvmMultifileClass

@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.feature.player.components.actions

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.data.settings.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.buttons.icon.UiIconButton
import app.n_zik.android.design.glass.actions.GlassActionCellHeight
import app.n_zik.android.design.glass.actions.GlassActionGroup
import app.n_zik.android.design.glass.actions.GlassFloatingActionIcon
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.feedback.GlassActionGroupMotionHost
import app.n_zik.android.design.glass.feedback.LocalGlassGroupPressMotion
import app.n_zik.android.design.glass.feedback.glassButtonFeedback
import app.n_zik.android.design.glass.feedback.glassControlIndication
import app.n_zik.android.design.glass.feedback.glassGroupPressMotion
import app.n_zik.android.design.glass.feedback.retainGlassButtonGesture
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.LocalSurfaceBackdropColor
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.material.surfaces.surfaceForegroundScrim
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassScope
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.loading.InlineCircularLoader
import app.n_zik.android.design.menu.entries.menuToggleSemantics
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toolbar.ToolbarGlyph
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.feature.player.components.controls.playerInformationControlBackdrop
import app.n_zik.android.feature.player.components.layout.PlayerReflowPlacement
import app.n_zik.android.feature.player.components.layout.playerReflowPlacement
import app.n_zik.android.feature.player.options.PlayerActionBarWidth

internal val LocalPlayerActionAvailable = staticCompositionLocalOf { true }
internal val LocalPlayerToolbarScrolling = staticCompositionLocalOf { false }

/** Full-player controls share the same physical side margins. */
const val PlayerControlsWidthFraction = .9f

/** Lower actions retain generous vertical padding independently of the upper bubbles. */
internal val PlayerBottomActionCellHeight = 48.dp
val PlayerActionToolbarHeight = 56.dp

/** Shares the resolved toolbar footprint with its legacy outer container. */
@Composable
fun rememberPlayerActionToolbarLayout(
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerActions),
    standalonePortrait: Boolean = false,
): PlayerActionToolbarLayout = remember { PlayerActionToolbarLayout() }
    .also { it.configure(settings, standalonePortrait) }

/** The plate draws this press feedback independently of its child actions. */
@Composable
fun Modifier.playerActionQueueTap(
    enabled: Boolean,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
    onClick: () -> Unit,
): Modifier = clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)

@Composable
internal fun Modifier.playerActionQueueSwipe(enabled: Boolean, onSwipeUp: () -> Unit): Modifier {
    val latestOnSwipeUp by rememberUpdatedState(onSwipeUp)
    return pointerInput(enabled) {
        // Even when off, recognize a drag so that lifting the finger cannot open through the tap action.
        var opened = false
        detectVerticalDragGestures(onDragStart = { opened = false }) { _, amount ->
            if (enabled && !opened && amount < 0f) {
                opened = true
                latestOnSwipeUp()
            }
        }
    }
}

@Composable
internal fun Modifier.playerActionTapFeedback(
    interaction: MutableInteractionSource?,
    shape: Shape,
    material: Boolean,
): Modifier = when {
    interaction == null -> this
    material -> glassButtonFeedback(interaction, shape, enabled = true, clipToBounds = true,
        retainPressUntilUp = false, animateMotion = false)
    else -> clip(shape).indication(interaction, glassControlIndication())
}

private data class PlayerToolbarStyle(
    val settings: GlassSettings,
    val actions: List<PlayerActionSlot>,
    val bounds: Map<Int, Rect>,
    val nativeBackground: Color,
    val contrastScrim: Color,
    val placementMotions: Map<String, PlayerReflowPlacement>,
    val isTopAction: Boolean = false,
    val horizontalOverflow: Boolean = false,
    val followLayout: Boolean = false,
    val singleDecoratedAction: Boolean = false,
    val onBounds: (Int, Rect) -> Unit,
)
private val LocalPlayerToolbar = staticCompositionLocalOf<PlayerToolbarStyle?> { null }

@Composable
internal fun hasPlayerActionToolbar(): Boolean = LocalPlayerToolbar.current != null

private val LocalPlayerSlotIndex = staticCompositionLocalOf { 0 }
internal val LocalPlayerActionSurface = staticCompositionLocalOf<Color?> { null }
internal val LocalPlayerActionToolbarBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Upper controls can refract the passive information plate where their surfaces overlap. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun PlayerTopAction(
    @DrawableRes icon: Int,
    color: Color,
    rotation: Float,
    onClick: () -> Unit,
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerActions),
    contentDescription: String? = null,
    glassFilm: Color? = null,
) {
    val settings = settings.inScope(GlassScope.PlayerActions)
    val backdrop = playerInformationControlBackdrop()
    val hold = toolbarInformation(contentDescription)
    val available = LocalPlayerActionAvailable.current
    CompositionLocalProvider(LocalGlassContainerBackdrop provides backdrop) {
    if (GlassFloatingActionIcon(painterResource(icon), onClick, size = GlassActionCellHeight,
            iconSize = 24.dp, iconModifier = Modifier.rotate(rotation), tint = color,
            settings = settings, contentDescription = contentDescription, filmColor = glassFilm,
            onLongClick = hold, enabled = available)) return@CompositionLocalProvider
    Box(Modifier.size(GlassActionCellHeight)
        .glassAreaContour(settings, GlassArea.ActionButtons, uiRoundnessShape())
        .clip(uiRoundnessShape()).combinedClickable(enabled = available, onClick = onClick, onLongClick = hold), contentAlignment = Alignment.Center) {
        ToolbarGlyph(painterResource(icon), contentDescription, tint = color,
            modifier = Modifier.rotate(rotation).size(24.dp))
    }
    }
}

/** A moved control keeps its behavior without participating in the lower toolbar's geometry. */
@Composable
internal fun PlayerPlacedTopAction(action: PlayerActionSlot, settings: GlassSettings) {
    val scopedSettings = settings.inScope(GlassScope.PlayerActions)
    val scope = rememberCoroutineScope()
    val motion = remember(action.id, scope) { PlayerReflowPlacement(scope) }
    val style = PlayerToolbarStyle(
        settings = scopedSettings,
        actions = listOf(action),
        bounds = emptyMap(),
        nativeBackground = Color.Transparent,
        contrastScrim = surfaceForegroundScrim(),
        placementMotions = mapOf(action.id to motion),
        isTopAction = true,
        onBounds = { _, _ -> },
    )
    CompositionLocalProvider(
        LocalPlayerToolbar provides style,
        LocalPlayerSlotIndex provides 0,
        LocalGlassScope provides GlassScope.PlayerActions,
    ) {
        Box(Modifier.size(GlassActionCellHeight), contentAlignment = Alignment.Center) { action.content() }
    }
}

/** Portrait matches the header margins; landscape retains the existing panel margins. */
@Composable
fun PlayerActionToolbar(
    actions: List<PlayerActionSlot>,
    modifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerActions),
    layout: PlayerActionToolbarLayout? = null,
    horizontalInsets: WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
    landscape: Boolean = isLandscape,
    nativeBackground: Color = Color.Transparent,
    drawSurface: Boolean = true,
    queueTapInteraction: MutableInteractionSource? = null,
    sparseBottomActionsSpacedEvenly: Boolean = SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT,
    widthPreset: PlayerActionBarWidth = PlayerActionBarWidth.Medium,
) {
    val settings = settings.inScope(GlassScope.PlayerActions)
    layout?.configure(settings)
    SideEffect { layout?.reconcile(actions) }
    val motionScope = rememberCoroutineScope()
    val placementMotions = remember(motionScope) { mutableMapOf<String, PlayerReflowPlacement>() }
    val activeMotions = actions.associate { action ->
        action.id to placementMotions.getOrPut(action.id) { PlayerReflowPlacement(motionScope) }
    }
    SideEffect { placementMotions.keys.retainAll(activeMotions.keys) }
    if (actions.isEmpty()) {
        return
    }
    val glass = settings.usesGlassMaterial(GlassArea.ActionButtons)
    val ownedToolbarBackdrop = rememberOwnedToolbarBackdrop(drawSurface, glass, actions)
    val toolbarBackdrop = if (drawSurface) ownedToolbarBackdrop else LocalPlayerActionToolbarBackdrop.current
    val followLayout = actions.count { it.changingWidth } == 1
    val arrangement = playerBottomActionSpacing(actions, sparseBottomActionsSpacedEvenly)
    val contrastBackdrop = LocalSurfaceBackdropColor.current
    val contrastScrim = surfaceForegroundScrim()
    val shape = uiRoundnessShape()
    val plate = if (glass) glassFilmColor(settings.forArea(GlassArea.ActionButtons), nativeBackground, menu = false) else nativeBackground
    val actionSurface = if (glass) effectiveSurfaceColor(contrastBackdrop ?: surfaceBackdropColor(), plate) else null
    val slot: @Composable (Int) -> Unit = { index ->
        val action = actions[index]
        key(action.id) {
            PlayerToolbarSlot(index, action, toolbarBackdrop)
        }
    }
    val rowModifier = Modifier.playerActionToolbarWidth(landscape, widthPreset)
    val contentInset = PlayerActionPanelHorizontalInset
    val requiredWidth = with(LocalDensity.current) {
        actions.sumOf { it.bottomTouchWidth.roundToPx() } + 2 * contentInset.roundToPx()
    }
    val maxNativeHeight = actions.maxOf { it.nativeHeight }
    val decorated = glass || settings.usesGlassContour(GlassArea.ActionButtons)
    Box(modifier.fillMaxWidth().windowInsetsPadding(horizontalInsets), contentAlignment = Alignment.Center) {
        BoxWithConstraints(rowModifier) {
            val overflow = constraints.hasBoundedWidth && requiredWidth > constraints.maxWidth
            val toolbarHeight = playerBottomToolbarHeight(maxNativeHeight, decorated)
            val bounds = remember(actions.map { it.id }, overflow) { mutableStateMapOf<Int, Rect>() }
            val style = PlayerToolbarStyle(settings, actions, bounds, nativeBackground,
                contrastScrim, activeMotions, horizontalOverflow = overflow, followLayout = followLayout,
                singleDecoratedAction = drawSurface && decorated && actions.size == 1) { index, rect ->
                if (!overflow) bounds[index] = rect
            }
            val row: @Composable () -> Unit = {
                CompositionLocalProvider(LocalPlayerActionSurface provides actionSurface) {
                    SurfaceForegroundContent(contrastBackdrop?.let { effectiveSurfaceColor(it, plate) }) {
                        PlayerToolbarRow(
                            actions, overflow, toolbarHeight, drawSurface, shape, contentInset,
                            arrangement, slot,
                        )
                    }
                }
            }
            val surface: @Composable () -> Unit = {
                ToolbarPlate(
                    style, drawSurface, glass, shape, ownedToolbarBackdrop, maxNativeHeight,
                    queueTapInteraction,
                )
            }
            ToolbarGroup(style, overflow, glass, toolbarHeight, settings, surface, row)
        }
    }
}

/** Owns the only click target; modifiers supplied by legacy callers affect the glyph alone. */
@Composable
fun PlayerActionIcon(
    @DrawableRes icon: Int,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    contentDescription: String? = null,
    loading: Boolean = false,
    selected: Boolean? = null,
    glyphBackground: Color? = null,
) {
    val style = LocalPlayerToolbar.current
    val selectedModifier = modifier.menuToggleSemantics(selected)
    val interactive = enabled && !loading
    val hold = onLongClick ?: toolbarInformation(contentDescription)
    if (style == null) {
        if (loading) {
            UiIconButton(onClick = onClick, enabled = false) {
                InlineCircularLoader(selectedModifier, color = color)
            }
        } else {
            IconButton(
                onClick, icon, color, selectedModifier, interactive,
                onLongClick = hold,
                contentDescription = contentDescription,
            )
        }
        return
    }
    PlayerActionCell(interactive, onClick, hold) {
        if (loading) {
            InlineCircularLoader(selectedModifier, color = color)
        } else {
            ToolbarGlyph(
                painterResource(icon), contentDescription, modifier = selectedModifier,
                tint = surfaceGlyphColor(color, glyphBackground ?: LocalPlayerActionSurface.current),
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun PlayerActionCell(
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val style = LocalPlayerToolbar.current ?: return
    val interactive = enabled && LocalPlayerActionAvailable.current
    val index = LocalPlayerSlotIndex.current
    val glass = style.settings.usesGlassMaterial(GlassArea.ActionButtons)
    val keepGlassGesture = interactive && glass && !style.horizontalOverflow
    val interaction = remember { MutableInteractionSource() }
    val shape = uiRoundnessShape()
    val nativeSize = style.actions[index].nativeHeight
    val placementMotion = requireNotNull(style.placementMotions[style.actions[index].id])
    val requested = when {
        style.isTopAction -> GlassActionCellHeight
        style.singleDecoratedAction -> maxOf(PlayerActionToolbarHeight, nativeSize)
        else -> maxOf(PlayerBottomActionCellHeight, nativeSize)
    }
    val cell: @Composable () -> Unit = {
        // The row still measures its original glyph slots. Only the interaction
        // canvas fills the free space around them, keeping every glyph center fixed.
        Box(Modifier.testTag("player.actionSlot.$index").then(if (style.isTopAction || style.horizontalOverflow) Modifier
            else Modifier.playerReflowPlacement(placementMotion, style.settings, followLayout = style.followLayout))) {
            Box(Modifier.actionTouchCanvas(style, index, requested, nativeSize)
                .clip(shape).retainGlassButtonGesture(keepGlassGesture)
                .glassGroupPressMotion(interaction, enabled = keepGlassGesture)
                .combinedClickable(interactionSource = interaction,
                indication = if (glass) null else glassControlIndication(), enabled = interactive,
                onClick = onClick, onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel), contentAlignment = Alignment.Center) {
                Box(Modifier.matchParentSize().glassButtonFeedback(interaction, shape,
                    enabled = interactive && glass, clipToBounds = true, retainPressUntilUp = keepGlassGesture,
                    animateMotion = !style.horizontalOverflow && LocalGlassGroupPressMotion.current == null), contentAlignment = Alignment.Center) { content() }
            }
        }
    }
    if (style.isTopAction) {
        TopActionPlate(style, placementMotion, nativeSize, shape, glass, cell)
    } else cell()
}

@Composable
private fun PlayerToolbarSlot(
    index: Int,
    action: PlayerActionSlot,
    toolbarBackdrop: Backdrop?,
) {
    CompositionLocalProvider(
        LocalPlayerSlotIndex provides index,
        LocalGlassScope provides GlassScope.PlayerActions,
    ) {
        val slotStyle = LocalPlayerToolbar.current
        Box(Modifier.onGloballyPositioned { coordinates ->
            slotStyle?.onBounds?.invoke(index, coordinates.boundsInParent())
        }) {
            if (action.spansTwoCells) {
                CompositionLocalProvider(LocalPlayerActionToolbarBackdrop provides toolbarBackdrop) {
                    action.content()
                }
            } else action.content()
        }
    }
}

@Composable
private fun PlayerToolbarRow(
    actions: List<PlayerActionSlot>,
    overflow: Boolean,
    toolbarHeight: Dp,
    drawSurface: Boolean,
    shape: Shape,
    contentInset: Dp,
    arrangement: Arrangement.Horizontal,
    slot: @Composable (Int) -> Unit,
) {
    if (overflow) {
        Row(
            Modifier.fillMaxWidth().height(toolbarHeight)
                .then(if (drawSurface) Modifier.clip(shape) else Modifier)
                .horizontalScroll(rememberScrollState()).padding(horizontal = contentInset)
                .testTag("player.actionToolbar.row"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEachIndexed { index, action ->
                Box(
                    Modifier.width(action.bottomTouchWidth).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    slot(index)
                }
            }
        }
    } else {
        Row(Modifier.fillMaxWidth().height(toolbarHeight).padding(horizontal = contentInset)
            .testTag("player.actionToolbar.row"), horizontalArrangement = arrangement,
            verticalAlignment = Alignment.CenterVertically) {
            actions.indices.forEach { slot(it) }
        }
    }
}

@Composable
private fun BoxScope.ToolbarPlate(
    style: PlayerToolbarStyle,
    drawSurface: Boolean,
    glass: Boolean,
    shape: Shape,
    ownedToolbarBackdrop: LayerBackdrop?,
    maxNativeHeight: Dp,
    queueTapInteraction: MutableInteractionSource?,
) {
    val settings = style.settings
    val nativeBackground = style.nativeBackground
    val contrastScrim = style.contrastScrim
    val treatment = when {
        !drawSurface -> Modifier
        glass -> Modifier.glassMaterial(settings.forArea(GlassArea.ActionButtons), shape,
            ownBackdrop = playerInformationControlBackdrop(), filmColor = nativeBackground,
            exportedBackdrop = ownedToolbarBackdrop)
        else -> Modifier.background(nativeBackground, shape)
            .glassAreaContour(settings, GlassArea.ActionButtons, shape)
    }
    Box(Modifier.matchParentSize().playerVisibleToolbarBounds(settings, nativeBackground, maxNativeHeight)
        .testTag(if (glass) "player.actionToolbar.material" else "player.actionToolbar.native")
        .then(if (drawSurface && contrastScrim.alpha > 0f) Modifier.background(contrastScrim, shape) else Modifier)
        .then(treatment)
        .playerActionTapFeedback(queueTapInteraction.takeIf { drawSurface }, shape, material = glass))
}

@Composable
private fun ToolbarGroup(
    style: PlayerToolbarStyle,
    overflow: Boolean,
    glass: Boolean,
    toolbarHeight: Dp,
    settings: GlassSettings,
    surface: @Composable () -> Unit,
    row: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalPlayerToolbar provides style, LocalPlayerToolbarScrolling provides overflow) {
        if (!glass) {
            surface()
            row()
        } else {
            GlassActionGroupMotionHost(!overflow && isGlassMotionAllowed(), Modifier.fillMaxWidth().height(toolbarHeight)) {
                surface()
                if (overflow) {
                    row()
                } else {
                    GlassActionGroup(settings, GlassArea.ActionButtons, modifier = Modifier.fillMaxWidth(),
                        separatorBefore = emptySet(), drawSurface = false) { row() }
                }
            }
        }
    }
}

@Composable
private fun TopActionPlate(
    style: PlayerToolbarStyle,
    placementMotion: PlayerReflowPlacement,
    nativeSize: Dp,
    shape: Shape,
    glass: Boolean,
    cell: @Composable () -> Unit,
) {
    val placement = if (style.horizontalOverflow) Modifier else Modifier.playerReflowPlacement(
        placementMotion, style.settings, followLayout = style.followLayout)
    GlassActionGroupMotionHost(glass && !style.horizontalOverflow && isGlassMotionAllowed(), placement.layout { measurable, constraints ->
        val surface = GlassActionCellHeight.roundToPx()
        val nativeWidth = nativeSize.roundToPx().coerceIn(constraints.minWidth, constraints.maxWidth)
        val child = measurable.measure(Constraints.fixed(surface, surface))
        layout(nativeWidth, surface) { child.place(Math.floorDiv(nativeWidth - surface, 2), 0) }
    }) {
        Box(Modifier.matchParentSize().requiredSize(GlassActionCellHeight)
            .testTag(if (glass) "player.actionToolbar.material" else "player.actionToolbar.native")
            .background(style.contrastScrim, shape)
            .then(if (glass) Modifier.glassMaterial(style.settings.forArea(GlassArea.ActionButtons), uiRoundnessShape(),
                ownBackdrop = playerInformationControlBackdrop(), filmColor = style.nativeBackground) else Modifier.background(style.nativeBackground, uiRoundnessShape())
                .glassAreaContour(style.settings, GlassArea.ActionButtons, uiRoundnessShape())))
        cell()
    }
}
private fun Modifier.actionTouchCanvas(
    style: PlayerToolbarStyle,
    index: Int,
    requested: Dp,
    nativeSize: Dp,
): Modifier = layout { measurable, constraints ->
    val width = playerActionTouchCanvasWidth(
        index, style.bounds, style.actions, style.horizontalOverflow, requested, nativeSize,
    )
    val slot = if (style.isTopAction) GlassActionCellHeight.roundToPx() else nativeSize.roundToPx()
    val canvas = measurable.measure(Constraints.fixed(width, requested.roundToPx()))
    val slotWidth = slot.coerceIn(constraints.minWidth, constraints.maxWidth)
    val slotHeight = slot.coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(slotWidth, slotHeight) {
        // Center alignment rounds a half pixel toward the positive side. Its
        // inverse must round down, including for an odd, larger touch canvas.
        canvas.place(Math.floorDiv(slotWidth - canvas.width, 2), Math.floorDiv(slotHeight - canvas.height, 2))
    }
}

@Composable
private fun rememberOwnedToolbarBackdrop(
    drawSurface: Boolean,
    glass: Boolean,
    actions: List<PlayerActionSlot>,
): LayerBackdrop? {
    return if (drawSurface && glass && actions.any { it.spansTwoCells })
        rememberLayerBackdrop() else null
}
