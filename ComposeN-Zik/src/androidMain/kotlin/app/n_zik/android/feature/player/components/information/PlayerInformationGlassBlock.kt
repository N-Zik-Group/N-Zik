package app.n_zik.android.feature.player.components.information

import kotlin.math.roundToInt

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCombinedBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.LocalSurfaceBackdropColor
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.surfaceForegroundScrim
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassContentCaptureEnabled
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.searchBubbleShape
import app.n_zik.android.feature.player.components.actions.playerActionToolbarWidth
import app.n_zik.android.feature.player.components.actions.playerLandscapeInformationWidth
import app.n_zik.android.feature.player.components.background.rememberPlayerBackdropRegionColor
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.PlayerTransportGeometry

/** Vertical breathing room shared by the information plate and overlay canvas clearance. */
val PlayerInformationVerticalPadding = 10.dp

internal class PlayerInformationBounds {
    var informationBackdrop by mutableStateOf<LayerBackdrop?>(null)
    var host: LayoutCoordinates? = null
    var viewportHost: LayoutCoordinates? = null
    var viewport by mutableStateOf<Rect?>(null)
    var toolbarHost: LayoutCoordinates? = null
    var toolbarBounds by mutableStateOf<Rect?>(null)
    var seekBarCoordinates: LayoutCoordinates? = null
    var seekBar by mutableStateOf<Rect?>(null)
    var durationCoordinates: LayoutCoordinates? = null
    var duration by mutableStateOf<Rect?>(null)
    val regions = mutableStateMapOf<Any, Rect>()
    val coordinates = mutableMapOf<Any, LayoutCoordinates>()
    val horizontalInsets = mutableMapOf<Any, Float>()
    val roles = mutableMapOf<Any, Any?>()
    var landscape: Boolean = false
    var horizontalPadding: Float = 0f
    var verticalPadding: Float = 0f

    fun surfaceBounds(): Rect? {
        val union = regions.values.reduceOrNull { a, b -> Rect(
            minOf(a.left, b.left), minOf(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }
            ?: return null
        val center = regions.filterKeys { it in horizontalInsets }.values.maxByOrNull { it.width }
            ?.center?.x ?: union.center.x
        val requestedRadius = maxOf(center - union.left, union.right - center) + horizontalPadding
        val availableRadius = viewport?.let { minOf(center - it.left, it.right - center).coerceAtLeast(0f) }
            ?: requestedRadius
        val radius = minOf(requestedRadius, availableRadius)
        val rail = if (landscape) toolbarBounds else null
        return Rect(rail?.left ?: (center - radius), union.top - verticalPadding,
            rail?.right ?: (center + radius), union.bottom + verticalPadding)
    }
    fun update() {
        val origin = host?.takeIf { it.isAttached } ?: return
        seekBar = seekBarCoordinates?.takeIf { it.isAttached }?.let {
            origin.localBoundingBoxOf(it, clipBounds = false)
        }
        duration = durationCoordinates?.takeIf { it.isAttached }?.let {
            origin.localBoundingBoxOf(it, clipBounds = false)
        }
        viewport = origin.localBoundingBoxOf(viewportHost?.takeIf { it.isAttached } ?: origin.findRootCoordinates(), clipBounds = false)
        toolbarBounds = toolbarHost?.takeIf { it.isAttached }?.let {
            origin.localBoundingBoxOf(it, clipBounds = false)
        }
        coordinates.forEach { (key, child) ->
            if (child.isAttached) {
                val rect = origin.localBoundingBoxOf(child, clipBounds = false)
                val inset = (horizontalInsets[key] ?: 0f).coerceAtMost(rect.width / 2f)
                regions[key] = Rect(rect.left + inset, rect.top, rect.right - inset, rect.bottom)
            } else regions.remove(key)
        }
    }
}

internal val LocalPlayerInformationBounds = staticCompositionLocalOf<PlayerInformationBounds?> { null }
private val LocalPlayerInformationRole = staticCompositionLocalOf<Any?> { null }

/** Exposes the track row separately from the durations underneath it. */
@Composable
fun Modifier.playerSeekBarBounds(): Modifier {
    val scope = LocalPlayerInformationBounds.current ?: return this
    DisposableEffect(scope) {
        onDispose { scope.seekBarCoordinates = null; scope.seekBar = null }
    }
    return testTag("player.seekBar.track").onPlaced {
        scope.seekBarCoordinates = it
        scope.update()
    }
}

/** Records the duration row whose text is vertically centered, without changing its measurement. */
@Composable
fun PlayerDurationBounds(content: @Composable () -> Unit) {
    val scope = LocalPlayerInformationBounds.current
    DisposableEffect(scope) {
        onDispose { scope?.durationCoordinates = null; scope?.duration = null }
    }
    Box(Modifier.testTag("player.timeline.duration").onPlaced {
        scope?.durationCoordinates = it
        scope?.update()
    }) { content() }
}

private val LocalPlayerInformationFilm = compositionLocalOf { Color.Transparent }
private val LocalContainLandscapeInformation = compositionLocalOf { false }

/** A passive plate follows metadata and time regions without changing their measurement. */
@Composable
fun PlayerInformationGlassBlock(
    modifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerHeader),
    landscape: Boolean = isLandscape,
    content: @Composable () -> Unit,
) {
    val settings = settings.inScope(GlassScope.PlayerHeader)
    if (LocalPlayerInformationBounds.current != null) {
        content()
        return
    }
    val material = settings.usesGlassMaterial(GlassArea.ActionButtons)
    val contour = settings.usesGlassContour(GlassArea.ActionButtons)
    val hasSurface = material || contour
    val scope = remember { PlayerInformationBounds() }
    val geometry = LocalPlayerTransportGeometry.current
    val shape = searchBubbleShape()
    val parent = LocalGlassContainerBackdrop.current
    scope.landscape = landscape
    scope.horizontalPadding = with(LocalDensity.current) { 10.dp.toPx() }
    scope.verticalPadding = with(LocalDensity.current) { PlayerInformationVerticalPadding.toPx() }
    DisposableEffect(geometry) {
        onDispose {
            geometry?.informationSurfaceTop = null
            geometry?.informationSurfaceBounds = null
            geometry?.landscapeInformationTopOutset = null
        }
    }
    val plate = rememberLayerBackdrop()
    val contrastScrim = surfaceForegroundScrim()
    val scrimLayer = rememberInformationScrim(material, parent, contrastScrim)
    val underlay = if (parent != null && scrimLayer != null) rememberCombinedBackdrop(parent, scrimLayer) else parent
    val childBackdrop = rememberInformationChildBackdrop(material, parent, underlay, plate)
    BindInformationBackdrop(geometry, childBackdrop, material)
    // Export the plate before children draw so it never samples controls or the seek lens.
    val surface = if (material) Modifier.glassMaterial(settings.forArea(GlassArea.ActionButtons), shape,
        ownBackdrop = underlay, separateWindow = underlay == null, exportedBackdrop = plate) else Modifier
    val film = if (material) glassFilmColor(settings.forArea(GlassArea.ActionButtons), null, menu = false)
        else Color.Transparent
    CompositionLocalProvider(LocalPlayerInformationBounds provides scope,
        LocalPlayerInformationFilm provides film,
        LocalContainLandscapeInformation provides (landscape && hasSurface),
        LocalGlassContainerBackdrop provides childBackdrop,
        LocalGlassMaterialSource provides childBackdrop) {
        Layout(modifier = modifier.onPlaced {
            scope.host = it; scope.viewportHost = geometry?.host; scope.update()
        }, content = {
            Box {
                if (landscape) {
                    // The landscape information plate keeps the original margins at every toolbar width.
                    Box(Modifier.matchParentSize().playerActionToolbarWidth(landscape = true)
                        .onPlaced { scope.toolbarHost = it; scope.update() })
                }
                content()
            }
            InformationPlates(hasSurface, material, contour, surface, settings, shape, contrastScrim, scrimLayer)
        }) { children, constraints ->
            val body = children[0].measure(constraints)
            val lookahead = isLookingAhead
            layout(body.width, body.height) {
                // Content placement publishes current coordinates before the passive pane
                // is measured. A resize never reuses the previous frame's plate geometry.
                body.placeRelative(0, 0)
                if (!lookahead) scope.update()
                val bounds = if (lookahead) null else scope.surfaceBounds()
                scope.publishBounds(geometry, hasSurface, landscape, lookahead, bounds)
                placeInformationLayers(children, body, hasSurface, bounds)
            }
        }
    }
}

/** Register only visible content; disposing a hidden section removes its previous geometry. */
@Composable
fun PlayerInformationGlassRegion(
    key: Any,
    vertical: Boolean = false,
    horizontalContentInset: Dp = 0.dp,
    landscapeTimelineInset: Dp? = null,
    content: @Composable () -> Unit,
) {
    val scope = LocalPlayerInformationBounds.current
    val token = remember(key) { Any() }
    var sampleRegion by remember { mutableStateOf<Rect?>(null) }
    val inset = with(LocalDensity.current) { horizontalContentInset.toPx() }
    DisposableEffect(scope, token) {
        onDispose {
            scope?.coordinates?.remove(token)
            scope?.horizontalInsets?.remove(token)
            scope?.regions?.remove(token)
            scope?.roles?.remove(token)
        }
    }
    val widthModifier = if (LocalContainLandscapeInformation.current && landscapeTimelineInset != null)
        Modifier.playerLandscapeInformationWidth(landscapeTimelineInset, horizontalContentInset) else Modifier
    val region = widthModifier.testTag("player.informationRegion.$key")
        .onGloballyPositioned { sampleRegion = it.boundsInWindow() }.onPlaced { child ->
        scope?.let {
            it.coordinates[token] = child
            it.horizontalInsets[token] = inset
            it.roles[token] = key
            it.update()
        }
    }
    // The later timeline may sample the information row, but neither may include its own recording.
    val parent = LocalGlassContainerBackdrop.current
    val information = rememberInformationCapture(scope, key, parent)
    val precedingInformation = if (key == "timeline") scope?.informationBackdrop else null
    val childBackdrop = if (precedingInformation != null && parent != null)
        rememberCombinedBackdrop(parent, precedingInformation) else parent
    val capture = if (information != null) region.layerBackdrop(information) else region
    // GetSeekBar emits a track Row, its 8dp spacer, then DurationIndicator.
    // Preserve their original parent Column flow; a Box would stack them at the same origin.
    CompositionLocalProvider(LocalPlayerInformationRole provides key,
        LocalGlassContainerBackdrop provides childBackdrop,
        LocalGlassMaterialSource provides if (precedingInformation != null) childBackdrop
            else LocalGlassMaterialSource.current) {
        InformationRegionContent(capture, vertical, content, sampleRegion)
    }
}

/** Include the actual passive capsule's overflow when measuring the outer pane, without layout padding. */
@Composable
internal fun Modifier.playerInformationGlassVisualBounds(): Modifier {
    val scope = LocalPlayerInformationBounds.current ?: return this
    val token = remember { Any() }
    val role = LocalPlayerInformationRole.current
    DisposableEffect(scope, token) {
        onDispose { scope.coordinates.remove(token); scope.regions.remove(token); scope.roles.remove(token) }
    }
    return onPlaced { child ->
        scope.coordinates[token] = child
        scope.roles[token] = role
        scope.update()
    }
}

@Composable
private fun GlassSettings.capturesInformation(): Boolean =
    usesGlassMaterial(GlassArea.ActionButtons) && glassContentCaptureEnabled(this)

@Composable
private fun rememberInformationChildBackdrop(
    material: Boolean,
    parent: Backdrop?,
    underlay: Backdrop?,
    plate: LayerBackdrop,
): Backdrop? {
    if (!material) return parent
    return if (underlay != null) rememberCombinedBackdrop(underlay, plate) else plate
}

@Composable
private fun BindInformationBackdrop(
    geometry: PlayerTransportGeometry?,
    childBackdrop: Backdrop?,
    material: Boolean,
) {
    DisposableEffect(geometry, childBackdrop, material) {
        if (geometry != null && material) geometry.informationBackdrop = childBackdrop
        onDispose {
            if (geometry?.informationBackdrop === childBackdrop) geometry?.informationBackdrop = null
        }
    }
}

@Composable
private fun InformationRegionContent(
    capture: Modifier,
    vertical: Boolean,
    content: @Composable () -> Unit,
    sampleRegion: Rect?,
) {
    val film = LocalPlayerInformationFilm.current
    val surface = rememberPlayerBackdropRegionColor(sampleRegion, useLocalSample = true, textFilm = film)
        ?: LocalSurfaceBackdropColor.current?.let { effectiveSurfaceColor(it, film) }
    val regionContent: @Composable () -> Unit = {
        if (vertical) Column(capture) { content() } else Box(capture) { content() }
    }
    SurfaceForegroundContent(surface,
        preferMeasuredText = true,
        content = regionContent)
}

@Composable
private fun rememberInformationCapture(scope: PlayerInformationBounds?, key: Any, parent: Backdrop?): LayerBackdrop? {
    val information = if (scope != null && key == "info" && parent != null) {
        val seek = rememberGlassSettings(GlassScope.PlayerSeek)
        val time = rememberGlassSettings(GlassScope.PlayerTime)
        if (seek.capturesInformation() || time.capturesInformation()) rememberLayerBackdrop() else null
    } else null
    DisposableEffect(scope, information) {
        if (information != null) scope?.informationBackdrop = information
        onDispose {
            scope?.let {
                if (information != null && it.informationBackdrop === information)
                    it.informationBackdrop = null
            }
        }
    }
    if (information != null) SideEffect { information.materialChanged() }
    return information
}

private fun Placeable.PlacementScope.placeInformationLayers(
    children: List<Measurable>,
    body: Placeable,
    hasSurface: Boolean,
    bounds: Rect?,
) {
    val scrimIndex = if (hasSurface) 2 else 1
    children.getOrNull(scrimIndex)?.measure(Constraints.fixed(body.width, body.height))
        ?.placeRelative(0, 0, zIndex = -2f)
    if (hasSurface) children.getOrNull(1)?.let { surface ->
        val pane = surface.measure(Constraints.fixed(
            bounds?.width?.roundToInt()?.coerceAtLeast(0) ?: 0,
            bounds?.height?.roundToInt()?.coerceAtLeast(0) ?: 0))
        pane.place(bounds?.left?.roundToInt() ?: 0, bounds?.top?.roundToInt() ?: 0, zIndex = -1f)
    }
}

private fun PlayerInformationBounds.publishBounds(
    geometry: PlayerTransportGeometry?,
    hasSurface: Boolean,
    landscape: Boolean,
    lookahead: Boolean,
    bounds: Rect?,
) {
    val origin = host?.takeIf { it.isAttached }?.let { geometry?.bounds(it) }
    val surfaceBounds = if (hasSurface) bounds?.let { rect ->
        origin?.let { rect.translate(it.left, it.top) }
    } else null
    val visibleTop = if (hasSurface) bounds?.top else regions.values.minOfOrNull { it.top }
    if (!lookahead) {
        geometry?.informationSurfaceTop = surfaceBounds?.top
        geometry?.informationSurfaceBounds = surfaceBounds
        geometry?.landscapeInformationTopOutset = if (landscape)
            visibleTop?.let { (-it).coerceAtLeast(0f) } else 0f
    }
}

@Composable
private fun rememberInformationScrim(material: Boolean, parent: Backdrop?, scrim: Color): LayerBackdrop? =
    if (material && parent != null && scrim.alpha > 0f) rememberLayerBackdrop() else null

@Composable
private fun InformationPlates(
    hasSurface: Boolean,
    material: Boolean,
    contour: Boolean,
    surface: Modifier,
    settings: GlassSettings,
    shape: Shape,
    contrastScrim: Color,
    scrimLayer: LayerBackdrop?,
) {
    if (hasSurface) Box(Modifier.testTag("player.informationBlock.surface")
        .then(if (material) surface else if (contour)
            Modifier.glassAreaContour(settings, GlassArea.ActionButtons, shape) else Modifier))
    if (contrastScrim.alpha > 0f) Box(
        Modifier.then(if (scrimLayer != null) Modifier.layerBackdrop(scrimLayer) else Modifier)
            .background(contrastScrim, shape),
    )
}
