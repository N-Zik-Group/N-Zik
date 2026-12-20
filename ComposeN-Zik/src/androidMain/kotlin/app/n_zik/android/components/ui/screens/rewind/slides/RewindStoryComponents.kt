package app.n_zik.android.components.ui.screens.rewind.slides

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.hypnoticcanvas.shaderBackground
import app.n_zik.android.R
import app.n_zik.android.components.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCombinedBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.components.glass.policy.glassContentCaptureEnabled
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.components.ui.screens.rewind.rewindCaptureMode
import app.n_zik.android.components.ui.screens.rewind.rewindShareCaptureActive
import app.n_zik.android.components.ui.screens.rewind.rewindSlideShaders
import app.n_zik.android.ui.styling.ColorPalette
import app.n_zik.android.ui.styling.Hsl
import app.n_zik.android.ui.styling.hsl

/** Derives the slide palette from the app palette and its dynamic accent. */
internal data class RewindColors(
    val ink: Color,
    val cream: Color,
    val purple: Color,
    val pink: Color,
    val red: Color,
    val orange: Color,
    val lime: Color,
    val blue: Color,
    val yellow: Color
) {
    companion object {
        /** Original deck defaults, used until RewindScreen publishes the themed palette. */
        val fallback = RewindColors(
            ink = Color(0xFF08070C),
            cream = Color(0xFFFFF6E6),
            purple = Color(0xFF461CF4),
            pink = Color(0xFFFF4B98),
            red = Color(0xFFE83B2F),
            orange = Color(0xFFFF5A2E),
            lime = Color(0xFFD9FF31),
            blue = Color(0xFF2369EB),
            yellow = Color(0xFFFFD72E)
        )

        fun fromPalette(palette: ColorPalette): RewindColors {
            val (hue, sat, _) = palette.accent.hsl
            // Every vivid color keeps the app's accent hue; the slides are told apart by tone
            // alone so the deck recolors as a coherent monochrome family with the theme.
            fun tonal(saturation: Float, lightness: Float) =
                Hsl(floatArrayOf(hue.mod(360f), saturation, lightness)).color
            return RewindColors(
                ink = palette.background0,
                cream = palette.text,
                lime = palette.accent,
                yellow = tonal(sat * 0.45f, 0.80f),
                pink = tonal(sat * 0.70f, 0.62f),
                blue = tonal(sat * 0.75f, 0.50f),
                orange = tonal(sat * 0.85f, 0.45f),
                purple = tonal(sat.coerceAtMost(0.9f), 0.35f),
                red = tonal(sat.coerceAtMost(0.9f), 0.26f)
            )
        }
    }

    /** ITU-R BT.709 relative luminance, 0 (black) to 1 (white). */
    private fun Color.luminance(): Float =
        0.2126f * red + 0.7152f * green + 0.0722f * blue

    /** Picks ink or cream using the luminance after the slide scrim. */
    fun textOn(background: Color): Color {
        val effective = lerp(ink, background, 1f - REWIND_SCRIM_ALPHA)
        val darkSide = if (ink.luminance() <= cream.luminance()) ink else cream
        val lightSide = if (darkSide == ink) cream else ink
        return if (effective.luminance() < 0.45f) lightSide else darkSide
    }

    /** Picks ink or cream for a solid surface above the scrim. */
    fun flatTextOn(surface: Color): Color {
        val darkSide = if (ink.luminance() <= cream.luminance()) ink else cream
        val lightSide = if (darkSide == ink) cream else ink
        return if (surface.luminance() < 0.45f) lightSide else darkSide
    }
}

/** Scrim laid over every slide background so the shader never washes out the typography. */
internal const val REWIND_SCRIM_ALPHA = 0.55f

/** Snapshot palette shared by composition and the frame drawing callbacks. */
internal val rewindColors = mutableStateOf(RewindColors.fallback)

/** Marks the active pager page so other pages can avoid animation work. */
internal val LocalRewindActive = staticCompositionLocalOf { true }

/** Warms shaders on the current and adjacent pages before a swipe completes. */
internal val LocalRewindShaderWarm = staticCompositionLocalOf { false }

/** Reserves the bottom edge for the brand so it cannot overlap slide content. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RewindStoryShell(
    page: Int,
    pageCount: Int,
    background: Color,
    progressColor: Color,
    modifier: Modifier = Modifier,
    onNext: (() -> Unit)? = null,
    onShareSlide: (() -> Unit)? = null,
    showProgress: Boolean = true,
    showBrand: Boolean = true,
    backgroundArt: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) {
    // During screenshot capture the deck renders its solid fallback: the capture canvas is
    // software-only, where the RuntimeShader cannot be replayed at all.
    val shader =
        if (LocalRewindShaderWarm.current && !rewindCaptureMode.value) {
            rewindSlideShaders.getOrNull(page)
        } else {
            null
        }
    // Ignore bar visibility so captures keep the same safe-area padding.
    val holdBarPadding = rewindShareCaptureActive.value
    // Toggling the share overlay cannot reflow the slide.
    val showShareButton = onShareSlide != null && LocalRewindActive.current && !rewindShareCaptureActive.value
    val capture = glassContentCaptureEnabled(rememberGlassSettings()) &&
        !rewindCaptureMode.value && !rewindShareCaptureActive.value
    val backgroundSource = if (capture) rememberLayerBackdrop() else null
    val foregroundSource = if (capture) rememberLayerBackdrop() else null
    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(enabled = onNext != null) { onNext?.invoke() }
    ) {
        // This sibling ends before every sampling card and action.
        Box(Modifier.matchParentSize().then(if (backgroundSource != null)
            Modifier.layerBackdrop(backgroundSource) else Modifier)) {
            // Dark scrim over every slide background so the bright shader colors (and the
            // solid fallback) never wash out the typography
            val scrim = rewindColors.value.ink.copy(alpha = REWIND_SCRIM_ALPHA)
            if (shader != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .shaderBackground(shader)
                        .background(scrim)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(background)
                        .background(scrim)
                )
            }
            backgroundArt()
        }
        CompositionLocalProvider(LocalGlassContainerBackdrop provides backgroundSource,
            LocalGlassMaterialSource provides backgroundSource) {
            Box(Modifier.matchParentSize().then(if (foregroundSource != null)
                Modifier.layerBackdrop(foregroundSource) else Modifier)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (holdBarPadding) {
                                Modifier.windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                            } else {
                                Modifier.statusBarsPadding()
                            }
                        )
                        .then(
                            if (holdBarPadding) {
                                Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                            } else {
                                Modifier.navigationBarsPadding()
                            }
                        )
                        .padding(horizontal = 20.dp)
                        .padding(top = 28.dp, bottom = if (showBrand) 58.dp else 36.dp)
                ) {
                    RewindStoryProgress(
                        page = page,
                        pageCount = pageCount,
                        color = progressColor,
                        visible = showProgress
                    )
                    Spacer(Modifier.height(16.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        content()
                    }
                }
                if (showBrand) {
                    RewindBrandBug(
                        foreground = progressColor,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .then(
                                if (holdBarPadding) {
                                    Modifier.windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
                                } else {
                                    Modifier.navigationBarsPadding()
                                }
                            )
                            .padding(end = 16.dp, bottom = 8.dp)
                    )
                }
            }
        }
        // The overlay share control may overlap slide text. Its source includes
        // preceding foreground, but the capture ends before this control itself.
        val shareSource = if (backgroundSource != null && foregroundSource != null)
            rememberCombinedBackdrop(backgroundSource, foregroundSource) else backgroundSource
        CompositionLocalProvider(LocalGlassContainerBackdrop provides shareSource,
            LocalGlassMaterialSource provides shareSource) {
            // Hide the share overlay instantly during export so it stays out of captured frames.
            AnimatedVisibility(
                visible = showShareButton,
                enter = scaleIn(
                    initialScale = 0.5f,
                    // Spring with a light overshoot: a smooth transition that still reads as a pop
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)
                ) + fadeIn(tween(200, easing = LinearOutSlowInEasing)),
                exit = if (rewindShareCaptureActive.value) {
                    // Export capture in flight: vanish instantly for a clean frame
                    fadeOut(tween(0))
                } else {
                    scaleOut(
                        targetScale = 0.8f,
                        animationSpec = tween(160, easing = FastOutLinearInEasing)
                    ) + fadeOut(tween(160, easing = FastOutLinearInEasing))
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 44.dp, end = 12.dp)
            ) {
                RewindShareSlideButton(
                    tint = progressColor.copy(alpha = 0.85f),
                    onClick = { onShareSlide?.invoke() }
                )
            }
        }
    }
}

/** Overlays the share action without changing slide layout. */
@Composable
internal fun RewindShareSlideButton(
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = rewindActionShape(RoundedCornerShape(14.dp))
    RewindActionFeedback(shape) { feedback, source ->
        Box(
            modifier = modifier.then(feedback)
                .size(40.dp)
                // Same rounded chrome as the deck's volume toggle (spec 3)
                .clip(shape)
                .iconBadgeBackground(rewindColors.value.cream.copy(alpha = 0.12f), shape)
                .clickable(interactionSource = source, indication = if (source == null) androidx.compose.foundation.LocalIndication.current else null, onClick = onClick)
        ) {
            Icon(
                painter = painterResource(R.drawable.share_social),
                contentDescription = stringResource(R.string.rewind_share_slide),
                tint = tint,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(24.dp)
            )
        }
    }
}

@Composable
private fun RewindStoryProgress(
    page: Int,
    pageCount: Int,
    color: Color,
    visible: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        repeat(pageCount) { index ->
            val alpha = if (!visible) 0f else when {
                index < page -> 0.82f
                index == page -> 1f
                else -> 0.22f
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(color.copy(alpha = alpha))
            )
        }
    }
}

@Composable
internal fun RewindBrandBug(
    foreground: Color,
    modifier: Modifier = Modifier
) {
    val textScale = LocalRewindTextScale.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher),
            contentDescription = null,
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(5.dp))
        )
        Text(
            text = stringResource(R.string.discord_presence_name),
            color = foreground.copy(alpha = 0.68f),
            fontSize = textScale.size(8.sp),
            lineHeight = textScale.size(9.sp),
            fontWeight = FontWeight.Black,
            letterSpacing = textScale.letterSpacing(0.9.sp)
        )
    }
}
