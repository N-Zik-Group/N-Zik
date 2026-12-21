package app.n_zik.android.design.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.n_zik.android.design.glass.artwork.GlassArtworkTint
import app.n_zik.android.design.glass.policy.LocalGlassArtworkTint
import app.n_zik.android.feature.player.components.artwork.ArtworkDisplayColors
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.lerpTo

/** Stable target that prevents scoped fades from restarting on global animation frames. */
val LocalPaletteFadeTarget = staticCompositionLocalOf<Appearance?> { null }

/** Continuous light-to-dark position of the visible app palette. */
val LocalPaletteDarkness = compositionLocalOf<Float?> { null }

@Composable
fun paletteDarkness(): Float = LocalPaletteDarkness.current ?: LocalAppearance.current.darkness

private val Appearance.darkness: Float get() = if (colorPalette.isDark) 1f else 0f

internal val LocalNativeSurfaceMix = compositionLocalOf<NativeSurfaceMix?> { null }
internal val LocalAmbientArtworkPaint = staticCompositionLocalOf<State<AmbientArtworkPaint?>?> { null }

/** The artwork roles outside the expanded player's own cover transition. */
internal data class AmbientArtworkPaint(
    val coverControl: Color,
    val lyricsForeground: Color,
    val lyricsSurface: Color,
    val visualizerForeground: Color,
    val glass: GlassArtworkTint,
) {
    fun at(target: AmbientArtworkPaint, fraction: Float) = AmbientArtworkPaint(
        coverControl = lerp(coverControl, target.coverControl, fraction),
        lyricsForeground = lerp(lyricsForeground, target.lyricsForeground, fraction),
        lyricsSurface = lerp(lyricsSurface, target.lyricsSurface, fraction),
        visualizerForeground = lerp(visualizerForeground, target.visualizerForeground, fraction),
        glass = glass.lerpTo(target.glass, fraction),
    )
}

internal fun ambientArtworkPaint(colors: ArtworkDisplayColors?, themeAccent: Color): AmbientArtworkPaint {
    val forceDark = colors?.forceDark == true
    val foreground = colors?.takeIf { it.colors != null || it.forceDark }?.foreground
    return AmbientArtworkPaint(
        coverControl = (if (forceDark) foreground else colors?.palette?.accent) ?: themeAccent,
        lyricsForeground = foreground ?: Color.DarkGray,
        lyricsSurface = colors?.takeIf { forceDark }?.background ?: themeAccent,
        visualizerForeground = foreground ?: Color.White,
        glass = GlassArtworkTint(colors?.dominant, if (forceDark) 1f else 0f),
    )
}

/** Tracks the coverage of the native black surface styles during a theme change. */
internal data class NativeSurfaceMix(
    val pitchBlack: Float,
    val pureBlack: Float,
    val miniPlayerBlack: Float = 0f,
    val transportBlack: Float = maxOf(pureBlack, miniPlayerBlack),
    val dynamicTransportAccent: Float = 0f,
    val lyricsBlackInk: Float = 0f,
) {
    fun at(target: NativeSurfaceMix, fraction: Float) = NativeSurfaceMix(
        pitchBlack + (target.pitchBlack - pitchBlack) * fraction,
        pureBlack + (target.pureBlack - pureBlack) * fraction,
        miniPlayerBlack + (target.miniPlayerBlack - miniPlayerBlack) * fraction,
        transportBlack + (target.transportBlack - transportBlack) * fraction,
        dynamicTransportAccent + (target.dynamicTransportAccent - dynamicTransportAccent) * fraction,
        lyricsBlackInk + (target.lyricsBlackInk - lyricsBlackInk) * fraction,
    )

    fun color(base: Color, pitchBlack: Color, pureBlack: Color): Color {
        val black = this.pitchBlack + this.pureBlack
        if (black <= 0f) return base
        val tint = lerp(pitchBlack, pureBlack, (this.pureBlack / black).coerceIn(0f, 1f))
        return lerp(base, tint, black.coerceIn(0f, 1f))
    }
}

private data class AppearanceFrame(
    val appearance: Appearance,
    val darkness: Float,
    val nativeSurfaceMix: NativeSurfaceMix?,
    val artworkTint: GlassArtworkTint?,
    val ambientArtwork: AmbientArtworkPaint?,
)

/** Returns a copy of this typography with every text style recolored while preserving each style's font size and other attributes. */
fun Typography.withColor(color: Color): Typography {
    if (hasDeferredColor) return withDeferredColor(color)
    return Typography(
        xxxs = xxxs.copy(color = color),
        xxs = xxs.copy(color = color),
        xs = xs.copy(color = color),
        s = s.copy(color = color),
        m = m.copy(color = color),
        l = l.copy(color = color),
        xl = xl.copy(color = color),
        xxl = xxl.copy(color = color),
        xxxl = xxxl.copy(color = color),
        xlxl = xlxl.copy(color = color),
    )
}
/** Interpolates palette and typography colors while taking shapes from [target]. */
fun fadeAppearance(from: Appearance, target: Appearance, fraction: Float): Appearance {
    val palette = from.colorPalette.lerpTo(target.colorPalette, fraction)
    return target.copy(
        colorPalette = palette,
        typography = target.typography.withColor(palette.text),
    )
}

data class AppearanceRetarget(
    val displayed: Appearance,
    val animateFrom: Appearance?,
)

fun appearanceRetarget(current: Appearance?, fadeFrom: Appearance?, target: Appearance): AppearanceRetarget = when {
    current == null -> AppearanceRetarget(displayed = target, animateFrom = null)
    fadeFrom == null -> AppearanceRetarget(displayed = target, animateFrom = null)
    current == target -> AppearanceRetarget(displayed = target, animateFrom = null)
    else -> AppearanceRetarget(displayed = target, animateFrom = current)
}

/** Compatibility entry point for content that explicitly consumes the animated appearance. */
@Composable
fun AnimatedAppearance(
    target: Appearance,
    fadeFrom: Appearance?,
    durationMillis: Int = 350,
    onFadeComplete: () -> Unit,
    content: @Composable (Appearance) -> Unit,
) {
    ProvideAnimatedAppearance(target, fadeFrom, durationMillis, onFadeComplete) {
        AnimatedAppearanceContent(content)
    }
}

@Composable
private fun AnimatedAppearanceContent(content: @Composable (Appearance) -> Unit) {
    content(LocalAppearance.current)
}

/** Provides animated colors to theme readers without passing frame values through [content]. */
@Composable
internal fun ProvideAnimatedAppearance(
    target: Appearance,
    fadeFrom: Appearance?,
    durationMillis: Int = 350,
    onFadeComplete: () -> Unit,
    targetNativeSurfaceMix: NativeSurfaceMix? = null,
    targetArtworkTint: GlassArtworkTint? = null,
    targetAmbientArtwork: AmbientArtworkPaint? = null,
    content: @Composable () -> Unit,
) {
    ProvideAppearanceAnimationClock {
        AnimatedAppearanceProvider(target, fadeFrom, durationMillis, onFadeComplete,
            targetNativeSurfaceMix, targetArtworkTint, targetAmbientArtwork, content)
    }
}

@Composable
private fun AnimatedAppearanceProvider(
    target: Appearance,
    fadeFrom: Appearance?,
    durationMillis: Int,
    onFadeComplete: () -> Unit,
    targetNativeSurfaceMix: NativeSurfaceMix?,
    targetArtworkTint: GlassArtworkTint?,
    targetAmbientArtwork: AmbientArtworkPaint?,
    content: @Composable () -> Unit,
) {
    var displayed by remember { mutableStateOf<AppearanceFrame?>(null) }

    val endpoint = AppearanceFrame(target, target.darkness, targetNativeSurfaceMix, targetArtworkTint, targetAmbientArtwork)
    LaunchedAppearanceAnimationEffect(fadeFrom, endpoint) {
        val previous = displayed
        val transition = appearanceRetarget(previous?.appearance, fadeFrom, target)
        val fromMix = previous?.nativeSurfaceMix
        val changingSurface = fadeFrom != null && fromMix != null && targetNativeSurfaceMix != null && fromMix != targetNativeSurfaceMix
        val fromTint = previous?.artworkTint ?: targetArtworkTint ?: GlassArtworkTint()
        val changingTint = fadeFrom != null && targetArtworkTint != null && targetArtworkTint != fromTint
        val fromArtwork = previous?.ambientArtwork
        val changingArtwork = fadeFrom != null && targetAmbientArtwork != null && fromArtwork != null &&
            targetAmbientArtwork != fromArtwork
        if (transition.animateFrom == null && !changingSurface && !changingTint && !changingArtwork) {
            displayed = endpoint
            if (fadeFrom != null) onFadeComplete()
            return@LaunchedAppearanceAnimationEffect
        }
        val from = transition.animateFrom
        val fromDarkness = previous?.darkness ?: from?.darkness ?: endpoint.darkness
        animateAppearanceFraction(durationMillis) { fraction ->
            displayed = AppearanceFrame(
                from?.let { fadeAppearance(it, target, fraction) } ?: target,
                fromDarkness + (endpoint.darkness - fromDarkness) * fraction,
                targetNativeSurfaceMix?.let { fromMix?.at(it, fraction) ?: it },
                targetArtworkTint?.let { fromTint.lerpTo(it, fraction) },
                targetAmbientArtwork?.let { fromArtwork?.at(it, fraction) ?: it },
            )
        }
        displayed = endpoint
        onFadeComplete()
    }

    val currentFrame = rememberUpdatedState(
        displayed.takeIf { fadeFrom != null } ?: endpoint,
    )
    val frame = currentFrame.value
    val carriedArtworkTint = rememberUpdatedState(targetArtworkTint)
    val artworkTint = remember {
        derivedStateOf {
            currentFrame.value.ambientArtwork?.glass ?: currentFrame.value.artworkTint ?:
                carriedArtworkTint.value ?: GlassArtworkTint()
        }
    }
    val ambientArtwork = remember { derivedStateOf { currentFrame.value.ambientArtwork } }
    CompositionLocalProvider(
        LocalAppearance provides frame.appearance,
        LocalPaletteDarkness provides frame.darkness,
        LocalNativeSurfaceMix provides frame.nativeSurfaceMix,
        LocalGlassArtworkTint provides artworkTint.takeIf { targetAmbientArtwork != null || targetArtworkTint != null },
        LocalAmbientArtworkPaint provides ambientArtwork.takeIf { targetAmbientArtwork != null },
        LocalPaletteFadeTarget provides target,
    ) {
        content()
    }
}
