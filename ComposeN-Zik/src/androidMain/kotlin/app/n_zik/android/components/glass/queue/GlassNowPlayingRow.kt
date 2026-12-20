package app.n_zik.android.components.glass.queue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import timber.log.Timber
import app.n_zik.android.components.glass.artwork.GlassArtworkContent
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCombinedBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.material.LocalSwipeMovingContent
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.components.glass.material.capture.RenderedMaterialBackdrop
import app.n_zik.android.components.glass.material.effectiveSurfaceColor
import app.n_zik.android.components.glass.material.glassAreaContour
import app.n_zik.android.components.glass.material.glassFilmColor
import app.n_zik.android.components.glass.material.glassMaterial
import app.n_zik.android.components.glass.material.glassNativeSurfaceTint
import app.n_zik.android.components.glass.material.surfaceBackdropColor
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.policy.LocalGlassArtworkColor
import app.n_zik.android.components.glass.policy.forArea
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.ui.feedback.HorizontallyInsetShape
import app.n_zik.android.components.ui.feedback.PressFeedbackHorizontalInset

/** Builds the native row input without sampling its containing page. */
@Composable
private fun rememberNowPlayingRowInput(backgroundColor: Color): Backdrop {
    val fill = rememberCanvasBackdrop { drawRect(backgroundColor) }
    val parent = (LocalGlassMaterialSource.current ?: LocalGlassContainerBackdrop.current)
        .takeIf { backgroundColor.alpha < 1f }
    val background = if (parent != null) rememberCombinedBackdrop(parent, fill) else fill
    return LocalQueueRowBackdrop.current ?: background
}

/** Active song highlight; the row's artwork, text and actions stay outside the material. */
@Composable
internal fun Modifier.glassNowPlayingRow(
    backgroundColor: Color,
    highlightColor: Color,
    shape: Shape,
    settings: GlassSettings = rememberGlassSettings(),
    exportedBackdrop: LayerBackdrop? = null,
    sceneBackdrop: Backdrop? = null,
    paintBase: Boolean = true,
    insetBackground: Boolean = false,
): Modifier {
    val base = when {
        !paintBase -> this
        insetBackground -> background(backgroundColor, shape)
        else -> background(backgroundColor)
    }
    val queueBackdrop = LocalQueueRowBackdrop.current
    if (LocalNativeQueueRows.current && queueBackdrop == null) return base.background(highlightColor, shape)
    if (!settings.usesGlassMaterial(GlassArea.NowPlaying)) return base.background(highlightColor, shape)
        .glassAreaContour(settings, GlassArea.NowPlaying, shape)

    val artworkColor = LocalGlassArtworkColor.current
    LaunchedEffect(settings.source, backgroundColor, highlightColor, artworkColor) {
        Timber.tag("GlassTintFlow").d(
            "NowPlaying inputs: source=%s, background=%08x, highlight=%08x, artwork=%s",
            settings.source, backgroundColor.toArgb(), highlightColor.toArgb(),
            artworkColor?.toArgb()?.toUInt()?.toString(16),
        )
    }

    // Queue scenes exclude this logical row's complete foreground and any objects in front of it.
    val rowBackdrop = sceneBackdrop ?: rememberNowPlayingRowInput(backgroundColor)
    val rowFilm = if (sceneBackdrop != null) queueNowPlayingFilm(settings, highlightColor) else highlightColor
    val latestHighlight = rememberUpdatedState(rowFilm)
    val drawHighlight: (DrawScope.() -> Unit)? = remember(settings.source, sceneBackdrop != null) {
        if (sceneBackdrop != null || settings.source == GlassTintSource.None)
            ({ drawRect(latestHighlight.value) }) else null
    }
    return base.glassMaterial(
        settings = settings.copy(rim = 0f),
        shape = shape,
        ownBackdrop = rowBackdrop,
        drawFilm = sceneBackdrop == null,
        onDrawTint = drawHighlight,
        exportedBackdrop = exportedBackdrop,
    ).glassAreaContour(settings, GlassArea.NowPlaying, shape)
}

@Composable
private fun queueNowPlayingFilm(settings: GlassSettings, highlight: Color): Color =
    glassNativeSurfaceTint(settings, highlight).let { it.copy(alpha = it.alpha * settings.film.coerceIn(0f, 1f)) }

/** Exposes only the immediate row surface; badges never sample a page containing their own glyph. */
@Composable
internal fun GlassSongRowSurface(
    backgroundColor: Color,
    highlightColor: Color?,
    shape: Shape,
    settings: GlassSettings = rememberGlassSettings(),
    useNowPlayingMaterial: Boolean = true,
    paintBackground: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val exported = rememberLayerBackdrop()
    val highlightShape = remember(shape) { HorizontallyInsetShape(shape) }
    val insetBackground = LocalSwipeMovingContent.current
    val queueCapture = rememberQueueRowSceneCapture(content)
    val parent = LocalGlassContainerBackdrop.current
    val material = useNowPlayingMaterial && highlightColor != null &&
        settings.usesGlassMaterial(GlassArea.NowPlaying) &&
        (!LocalNativeQueueRows.current || LocalQueueRowBackdrop.current != null)
    SideEffect {
        queueCapture?.material = exported.takeIf { material }
        queueCapture?.surfaceShape = shape
    }
    val nativeSurface = rememberCanvasBackdrop {
        // These are the exact same flat fills painted by the native row below.
        if (paintBackground) {
            if (insetBackground) drawOutline(highlightShape.createOutline(size, layoutDirection, this), backgroundColor)
            else drawRect(backgroundColor)
        }
        if (highlightColor != null) drawOutline(highlightShape.createOutline(size, layoutDirection, this), highlightColor)
    }
    val nativeUnderlay = if (paintBackground && !insetBackground && backgroundColor.alpha >= 1f) null
        else LocalQueueRowBackdrop.current ?: parent
            ?: if (!paintBackground) rememberCanvasBackdrop { drawRect(backgroundColor) } else null
    val backdrop = if (material) exported else if (nativeUnderlay != null)
        rememberCombinedBackdrop(nativeUnderlay, nativeSurface) else nativeSurface
    val queueUnderlay = LocalQueueRowBackdrop.current
    val sceneBackdrop = if (material && queueUnderlay != null) queueCapture?.source(queueUnderlay) else null
    val surface = if (material) Modifier
    else if (useNowPlayingMaterial && highlightColor != null) {
        Modifier.glassNowPlayingRow(backgroundColor, highlightColor, highlightShape, settings,
            paintBase = paintBackground, insetBackground = insetBackground)
    } else {
        (when {
            !paintBackground -> Modifier
            insetBackground -> Modifier.background(backgroundColor, highlightShape)
            else -> Modifier.background(backgroundColor)
        })
            .then(if (highlightColor != null) Modifier.background(highlightColor, highlightShape) else Modifier)
    }
    val materialSource = if (sceneBackdrop != null) {
        remember(exported) { RenderedMaterialBackdrop(exported) }
    } else if (material) {
        val raw = rememberNowPlayingRowInput(backgroundColor)
        val accent = rememberCanvasBackdrop {
            if (settings.source == GlassTintSource.None) drawRect(highlightColor)
        }
        rememberCombinedBackdrop(raw, accent)
    } else backdrop
    val capturedSurface = queueCapture?.modifier?.then(surface) ?: surface
    val foregroundSurface = if (material) {
        val background = effectiveSurfaceColor(surfaceBackdropColor(), backgroundColor)
        val film = if (sceneBackdrop != null) queueNowPlayingFilm(settings, highlightColor)
            else glassFilmColor(settings.forArea(GlassArea.NowPlaying), role = null, menu = false)
        val plate = effectiveSurfaceColor(background, film)
        if (sceneBackdrop == null && settings.source == GlassTintSource.None)
            effectiveSurfaceColor(plate, highlightColor) else plate
    } else null
    Box(modifier, propagateMinConstraints = true) {
        if (material) {
            if (paintBackground && !insetBackground) {
                Box(Modifier.matchParentSize().background(backgroundColor))
            }
            // Measure the optical surface inside the inset so its shader sees the real rounded bounds.
            Box(Modifier.matchParentSize().padding(horizontal = PressFeedbackHorizontalInset)
                .glassNowPlayingRow(backgroundColor, highlightColor, shape, settings,
                    exportedBackdrop = exported, sceneBackdrop = sceneBackdrop,
                    paintBase = paintBackground && insetBackground, insetBackground = insetBackground))
        }
        CompositionLocalProvider(LocalGlassContainerBackdrop provides backdrop,
            LocalGlassMaterialSource provides materialSource) {
            GlassArtworkContent(settings, material, foregroundSurface) {
                content(capturedSurface)
            }
        }
    }
}
