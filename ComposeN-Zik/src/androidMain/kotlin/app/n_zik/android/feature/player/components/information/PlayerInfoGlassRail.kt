package app.n_zik.android.feature.player.components.information

import kotlin.math.roundToInt

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.OnGloballyPositionedModifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.glass.feedback.GlassGroupPressMotion
import app.n_zik.android.design.glass.feedback.GlassHighlightIndication
import app.n_zik.android.design.glass.feedback.GlassHighlightPointerTracker
import app.n_zik.android.design.glass.feedback.InteractiveHighlight
import app.n_zik.android.design.glass.feedback.LocalGlassGroupPressMotion
import app.n_zik.android.design.glass.feedback.LocalGlassRippleActive
import app.n_zik.android.design.glass.feedback.glassButtonFeedback
import app.n_zik.android.design.glass.feedback.glassButtonMotion
import app.n_zik.android.design.glass.feedback.glassControlIndication
import app.n_zik.android.design.glass.feedback.glassGroupPressMotion
import app.n_zik.android.design.glass.feedback.retainGlassButtonGesture
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.interactionPolicy
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.uiRoundnessShape

private class PlayerInfoRailMotion(
    val controller: GlassGroupPressMotion,
    val scope: PlayerInfoGlassRailScope,
    val bounds: Rect,
)

private val LocalPlayerInfoRailMotion = staticCompositionLocalOf<PlayerInfoRailMotion?> { null }
private val LocalPlayerInfoRail = staticCompositionLocalOf<PlayerInfoGlassRailScope?> { null }
private val LocalPlayerInfoIconFilm = compositionLocalOf<Color?> { null }

/** Apply one host-space transform only to the connected pane and its glyphs, never the row text. */
@Composable
private fun Modifier.playerInfoRailMotion(motion: PlayerInfoRailMotion?): Modifier {
    if (motion == null) return this
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    return onGloballyPositioned { coordinates = it }.drawWithContent {
        val node = coordinates?.takeIf { it.isAttached }
        val nodeBounds = node?.let(motion.scope::boundsOf)
        if (nodeBounds == null) {
            drawContent()
        } else {
            val frame = glassButtonMotion(motion.bounds.size, 4.dp.toPx(), motion.controller.highlight)
            val pivot = motion.bounds.center - nodeBounds.topLeft
            withTransform({
                translate(frame.x, frame.y)
                scale(frame.scaleX, frame.scaleY, pivot)
            }) { this@drawWithContent.drawContent() }
        }
    }
}

@Composable
private fun playerInfoUsesLocalHighlight(settings: GlassSettings): Boolean {
    val optical = settings.usesGlassMaterial(GlassArea.ActionButtons) || settings.usesGlassContour(GlassArea.ActionButtons)
    // A standalone icon with an active ripple has no global indication to draw its halo.
    return optical || (settings.enabled && !LocalGlassRippleActive.current &&
        settings.interactionPolicy().rippleIntensity > 0f)
}

/** The bounds modifier identifies the action even while its glyph is unresolved or changing. */
private class PlayerInfoRailSlot(private val report: (LayoutCoordinates) -> Unit) : OnGloballyPositionedModifier {
    val interaction = MutableInteractionSource()

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) = report(coordinates)
}

@Composable
private fun Modifier.playerInfoInteraction(): MutableInteractionSource =
    foldIn<MutableInteractionSource?>(null) { source, element ->
        (element as? PlayerInfoRailSlot)?.interaction ?: source
    } ?: remember { MutableInteractionSource() }

/** Keeps the original row slot and glyph while giving either feedback style a full button canvas. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerInfoIconButton(
    onClick: () -> Unit,
    @DrawableRes icon: Int?,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerInformation),
    adjustGlyphContrast: Boolean = true,
    inactiveColor: Color? = null,
    linked: Boolean = true,
) {
    val settings = settings.inScope(GlassScope.PlayerInformation)
    val localHighlight = playerInfoUsesLocalHighlight(settings)
    val interaction = modifier.playerInfoInteraction()
    val connected = LocalPlayerInfoRail.current?.owns(interaction) == true
    val feedbackEnabled = enabled && settings.enabled
    val shape = uiRoundnessShape()
    val groupMotion = LocalGlassGroupPressMotion.current
    val railMotion = LocalPlayerInfoRailMotion.current
    val film by rememberUpdatedState(LocalPlayerInfoIconFilm.current)
    val activeTint by rememberUpdatedState(color)
    val inactiveTint by rememberUpdatedState(inactiveColor)
    val adjustContrast by rememberUpdatedState(adjustGlyphContrast)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val glyphWidth = maxWidth
        val glyphHeight = maxHeight
        Box(Modifier.matchParentSize().layout { measurable, constraints ->
            // The minimum row-center distance is 35dp (26dp + 10dp gap + 24dp).
            val canvasSize = 34.dp.roundToPx()
            val canvas = measurable.measure(Constraints.fixed(canvasSize, canvasSize))
            layout(constraints.maxWidth, constraints.maxHeight) {
                canvas.place((constraints.maxWidth - canvasSize) / 2, (constraints.maxHeight - canvasSize) / 2)
            }
        }.testTag("player.infoIcon.canvas.$icon")
            .retainGlassButtonGesture(feedbackEnabled)
            .glassGroupPressMotion(interaction, feedbackEnabled)
            .playerInfoRailMotion(railMotion)
            .glassButtonFeedback(interaction, shape, feedbackEnabled,
                retainPressUntilUp = true, animateMotion = groupMotion == null,
                drawHighlight = localHighlight && !connected, settings = settings)
            .clip(shape)
            .combinedClickable(interactionSource = interaction,
                indication = if (localHighlight || connected) null else glassControlIndication(),
                enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
            Crossfade(
                targetState = icon?.let { it to (linked && it != R.drawable.unknown) },
                animationSpec = tween(400),
                modifier = Modifier.requiredSize(glyphWidth, glyphHeight).graphicsLayer {
                    val glyphScale = if (settings.enabled) .85f else 1f
                    scaleX = glyphScale
                    scaleY = glyphScale
                },
                label = "playerInfoGlyph",
            ) { target ->
                if (target != null) {
                    val (glyph, active) = target
                    val inactive = inactiveTint?.takeUnless { active }
                    val plate = film
                    val displayedColor = inactive ?: if (plate == null || !adjustContrast) activeTint
                    else surfaceGlyphColor(activeTint, plate = plate)
                    val glyphTint = remember(displayedColor) { ColorFilter.tint(displayedColor) }
                    Image(painterResource(glyph), null, colorFilter = glyphTint,
                        modifier = Modifier.fillMaxSize().testTag("player.infoIcon.glyph.$glyph"))
                }
            }
        }
    }
}

/** Measures the native icon slots without owning their gestures or layout. */
@Stable
class PlayerInfoGlassRailScope internal constructor() {
    internal var album by mutableStateOf<Rect?>(null)
    internal var artist by mutableStateOf<Rect?>(null)

    private var hostCoordinates: LayoutCoordinates? = null
    private var albumCoordinates: LayoutCoordinates? = null
    private var artistCoordinates: LayoutCoordinates? = null
    private val albumSlot = PlayerInfoRailSlot { albumCoordinates = it; updateBounds() }
    private val artistSlot = PlayerInfoRailSlot { artistCoordinates = it; updateBounds() }

    internal fun owns(source: MutableInteractionSource) =
        source === albumSlot.interaction || source === artistSlot.interaction

    /** Each measured half follows the UI corners inside the shared rail outline. */
    @Composable
    internal fun Highlights(settings: GlassSettings, shape: Shape) {
        val policy = settings.interactionPolicy()
        if (policy.rippleIntensity <= 0f) return
        val indication = if (LocalGlassRippleActive.current) LocalIndication.current else remember(policy) {
            GlassHighlightIndication(GlassHighlightPointerTracker(), policy = policy)
        }
        Column(Modifier.fillMaxSize().clip(shape)) {
            val half = Modifier.fillMaxWidth().weight(1f).clip(shape)
            Box(half.indication(albumSlot.interaction, indication))
            Box(half.indication(artistSlot.interaction, indication))
        }
    }

    internal fun surfaceBounds(visible: Boolean, padding: Float): Rect? {
        val albumBounds = album
        val artistBounds = artist
        if (!visible || albumBounds == null || artistBounds == null) return null
        return Rect(
            minOf(albumBounds.left, artistBounds.left) - padding,
            minOf(albumBounds.top, artistBounds.top) - padding,
            maxOf(albumBounds.right, artistBounds.right) + padding,
            maxOf(albumBounds.bottom, artistBounds.bottom) + padding,
        )
    }

    internal fun boundsOf(coordinates: LayoutCoordinates): Rect? =
        hostCoordinates?.takeIf { it.isAttached }?.localBoundingBoxOf(coordinates, clipBounds = false)

    internal fun updateHost(coordinates: LayoutCoordinates) {
        hostCoordinates = coordinates
        updateBounds()
    }

    private fun updateBounds() {
        val host = hostCoordinates?.takeIf { it.isAttached } ?: return
        album = albumCoordinates?.takeIf { it.isAttached }?.let {
            host.localBoundingBoxOf(it, clipBounds = false)
        }
        artist = artistCoordinates?.takeIf { it.isAttached }?.let {
            host.localBoundingBoxOf(it, clipBounds = false)
        }
    }

    /** Attach to the existing album icon's modifier. */
    fun Modifier.albumIconBounds(): Modifier = then(albumSlot)

    /** Attach to the existing artist icon's modifier. */
    fun Modifier.artistIconBounds(): Modifier = then(artistSlot)
}

/** Adds one passive capsule behind the original information rows and their spacer. */
@Composable
fun PlayerInfoGlassRail(
    iconsVisible: Boolean,
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerInformation),
    content: @Composable PlayerInfoGlassRailScope.() -> Unit,
) {
    val settings = settings.inScope(GlassScope.PlayerInformation)
    val scope = remember(iconsVisible) { PlayerInfoGlassRailScope() }
    val padding = with(LocalDensity.current) { 6.dp.toPx() }
    val material = settings.usesGlassMaterial(GlassArea.ActionButtons)
    val actionSettings = settings.forArea(GlassArea.ActionButtons)
    val contour = settings.usesGlassContour(GlassArea.ActionButtons)
    val shape = uiRoundnessShape()
    val backdrop = LocalGlassContainerBackdrop.current
    val bounds = scope.surfaceBounds(iconsVisible && (material || contour), padding)
    val motion = if (material && isGlassMotionAllowed() && bounds != null) {
        val coroutineScope = rememberCoroutineScope()
        val controller = remember(coroutineScope) { GlassGroupPressMotion(InteractiveHighlight(coroutineScope)) }
        remember(controller, scope, bounds) { PlayerInfoRailMotion(controller, scope, bounds) }
    } else null
    val iconFilm = if (material && bounds != null) glassFilmColor(actionSettings, null, menu = false) else null
    Box(Modifier.onGloballyPositioned(scope::updateHost)) {
        if (bounds != null) {
            // matchParentSize leaves the rows in charge of layout and avoids a zero-sized optical host.
            Box(Modifier.matchParentSize().layout { measurable, constraints ->
                val surface = measurable.measure(Constraints.fixed(bounds.width.roundToInt(), bounds.height.roundToInt()))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    surface.place(bounds.left.roundToInt(), bounds.top.roundToInt())
                }
            }.playerInformationGlassVisualBounds().testTag("player.infoRail.surface")
                .playerInfoRailMotion(motion)
                .then(if (material) Modifier.glassMaterial(actionSettings, shape,
                    ownBackdrop = backdrop, separateWindow = backdrop == null)
                else Modifier.glassAreaContour(settings, GlassArea.ActionButtons, shape))) {
                scope.Highlights(settings, shape)
            }
        }
        CompositionLocalProvider(LocalGlassGroupPressMotion provides motion?.controller,
            LocalPlayerInfoRailMotion provides motion,
            LocalPlayerInfoRail provides if (bounds == null) null else scope,
            LocalPlayerInfoIconFilm provides iconFilm) {
            Column { scope.content() }
        }
    }
}
