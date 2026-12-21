package app.n_zik.android.components.ui.loading

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.n_zik.android.components.glass.policy.isGlassMotionAllowed
import app.n_zik.android.enums.appearance.TransitionEffect
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.transitionEffectKey

internal const val SHIMMER_FADE_MS = 220

@Composable
internal fun shimmerMotionEnabled(): Boolean {
    LocalShimmerClock.current?.let { return it.motion }
    val transition by rememberPreference(transitionEffectKey, TransitionEffect.Fade)
    return transition != TransitionEffect.None && isGlassMotionAllowed()
}

@Composable
internal fun rememberShimmerAlpha(loading: Boolean, initialAlpha: Float = 0f): State<Float> {
    val target = if (loading) 1f else 0f
    if (!shimmerMotionEnabled()) return rememberUpdatedState(target)
    val opacity = remember { Animatable(initialAlpha) }
    LaunchedEffect(loading) {
        if (opacity.value != target) opacity.animateTo(target, tween(SHIMMER_FADE_MS))
    }
    return opacity.asState()
}

private val LocalPlaceholder = compositionLocalOf { false }

@Composable
internal fun rememberShimmerTransition(loading: Boolean): ShimmerTransition {
    val animate = !LocalPlaceholder.current && shimmerMotionEnabled()
    val target = if (loading) 1f else -1f
    val phase = remember(animate) { Animatable(if (loading && animate) 0f else target) }
    if (animate) {
        LaunchedEffect(loading) {
            if (phase.value != target) {
                phase.animateTo(target, tween(SHIMMER_FADE_MS, easing = LinearEasing))
            }
        }
    }
    val progress = if (animate) phase.asState() else rememberUpdatedState(target)
    return remember(loading, progress) { ShimmerTransition(loading, progress) }
}

// Positive values draw the skeleton, negative values draw the ready layer.
@Stable
internal class ShimmerTransition(private val loading: Boolean, private val phase: State<Float>) {
    val placeholderVisible by derivedStateOf { loading || phase.value > 0f }

    private val retainFrame by derivedStateOf { !loading || phase.value < 0f }

    @Composable
    fun SlotContent(modifier: Modifier, content: @Composable () -> Unit) {
        if (!retainFrame) return
        // Keep only the drawing during reverse. The model may already be null.
        val frame = rememberGraphicsLayer()
        if (loading) {
            Box(modifier.drawWithContent {
                frame.alpha = (-phase.value).coerceIn(0f, 1f)
                drawLayer(frame)
            })
        } else {
            Box(modifier.drawWithContent {
                frame.record { this@drawWithContent.drawContent() }
                frame.alpha = (-phase.value).coerceIn(0f, 1f)
                drawLayer(frame)
            }) { content() }
        }
    }

    fun contentModifier(): Modifier = Modifier.graphicsLayer {
        alpha = (-phase.value).coerceIn(0f, 1f)
    }

    @Composable
    fun Content(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        val layer = if (loading) modifier.clearAndSetSemantics {} else modifier
        Box(layer.then(contentModifier()), propagateMinConstraints = true) { content() }
    }

    @Composable
    fun Placeholder(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        if (placeholderVisible) {
            Box(modifier.clearAndSetSemantics {}.graphicsLayer { alpha = phase.value.coerceIn(0f, 1f) }) {
                CompositionLocalProvider(LocalPlaceholder provides true, content = content)
            }
        }
    }
}

/** Only the decorative layer is retained. The live content can take input immediately. */
@Composable
internal fun ShimmerFade(
    loading: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (LocalPlaceholder.current) {
        if (loading) Box(modifier.clearAndSetSemantics {}) { content() }
        return
    }
    val opacity = rememberShimmerAlpha(loading)
    val visible by remember(opacity) { derivedStateOf { opacity.value > 0f } }
    if (loading || visible) {
        Box(modifier.clearAndSetSemantics {}.graphicsLayer { alpha = opacity.value }) {
            content()
        }
    }
}

@Composable
internal fun ShimmerSlot(
    loading: Boolean,
    placeholder: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val transition = rememberShimmerTransition(loading)
    Box {
        transition.SlotContent(if (loading) Modifier.matchParentSize() else Modifier, content)
        transition.Placeholder(if (loading) Modifier else Modifier.matchParentSize(), placeholder)
    }
}

@Composable
internal fun ArtworkShimmerSlot(
    loading: Boolean,
    placeholder: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Box {
        if (!loading) content()
        ShimmerFade(loading, if (loading) Modifier else Modifier.matchParentSize(), placeholder)
    }
}

@PublishedApi
@Composable
internal fun rememberShimmerRows(pending: Boolean, count: Int): ShimmerRows {
    val motion = shimmerMotionEnabled()
    val alpha = remember(motion) { Animatable(if (pending) 0f else 1f) }
    val entrance = remember(pending, motion) { Animatable(if (pending && motion) 0f else 1f) }
    val existing = remember { mutableIntStateOf(count) }
    if (pending) SideEffect { existing.intValue = count }
    LaunchedEffect(pending, motion) {
        if (pending) {
            alpha.snapTo(0f)
            if (motion) entrance.animateTo(1f, tween(SHIMMER_FADE_MS))
        } else if (motion && alpha.value < 1f) {
            alpha.animateTo(1f, tween(SHIMMER_FADE_MS / 2, delayMillis = SHIMMER_FADE_MS / 2))
        }
    }
    return ShimmerRows(if (motion) alpha.asState() else null, if (pending) count else existing.intValue, entrance.asState())
}

@PublishedApi
internal class ShimmerRows(
    private val opacity: State<Float>?,
    private val existing: Int,
    private val entrance: State<Float>? = null,
) {
    val revealing by derivedStateOf { (opacity?.value ?: 1f) < 1f }

    fun placeholderModifier(): Modifier = Modifier.graphicsLayer { alpha = entrance?.value ?: 1f }

    fun modifier(index: Int): Modifier = if (index < existing || opacity == null) Modifier
        else Modifier.graphicsLayer { alpha = opacity.value }
}

// Lazy layouts keep the departing graphics layer at its old position without adding
// items to the scroll range. Only the placeholder participates in that transition.
@Composable
@PublishedApi
internal fun LazyItemScope.LazyShimmer(rows: ShimmerRows, content: @Composable () -> Unit) {
    val exit = if (shimmerMotionEnabled()) tween<Float>(SHIMMER_FADE_MS / 2) else null
    LazyShimmerLayer(Modifier.animateItem(null, null, exit).then(rows.placeholderModifier()), content)
}

@Composable
internal fun LazyGridItemScope.LazyShimmer(rows: ShimmerRows, content: @Composable () -> Unit) {
    val exit = if (shimmerMotionEnabled()) tween<Float>(SHIMMER_FADE_MS / 2) else null
    LazyShimmerLayer(Modifier.animateItem(null, null, exit).then(rows.placeholderModifier()), content)
}

@Composable
private fun LazyShimmerLayer(modifier: Modifier, content: @Composable () -> Unit) {
    if (LocalPlaceholder.current) content()
    else Box(modifier.clearAndSetSemantics {}) { content() }
}
