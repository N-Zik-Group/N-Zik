package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

import app.n_zik.android.components.glass.isGlassMotionAllowed
import app.n_zik.android.core.coil.ArtworkLoadingGroup
import app.n_zik.android.core.coil.LocalArtworkLoadingGroup
import app.n_zik.android.ui.components.ShimmerHost

internal fun pendingShelfSlots(received: Int, expected: Int, pending: Boolean): Int =
    if (pending) (expected - received).coerceAtLeast(0) else 0

internal class ShelfReveals {
    val queue = Mutex()
    private val seen = LinkedHashSet<Any>()
    fun contains(id: Any) = id in seen
    fun mark(id: Any) {
        seen.add(id)
        if (seen.size > 2048) seen.remove(seen.first())
    }
}

private val LocalRevealQueue = compositionLocalOf<ShelfReveals?> { null }

private val LocalShelfLoading = compositionLocalOf { true }

@Composable
internal fun ProgressiveShelfHost(
    reveals: ShelfReveals = remember { ShelfReveals() },
    loading: Boolean = true,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalRevealQueue provides reveals, LocalShelfLoading provides loading, content = content)
}

/** Keep the last response in the reveal queue through lazy layout, never a later scroll. */
@Composable
internal fun homeRevealPending(loading: Boolean): Boolean {
    val waiting = remember { mutableStateOf(loading) }
    LaunchedEffect(loading) {
        if (!loading && waiting.value) withFrameNanos { }
        waiting.value = loading
    }
    return loading || waiting.value
}

/** Keep Coil composed so each card uses its own request and the normal error fallback. */
@Composable
internal fun ProgressiveShelfItem(
    id: Any,
    modifier: Modifier = Modifier,
    placeholder: @Composable () -> Unit,
    content: @Composable () -> Unit,
) = key(id) {
    val group = remember { ArtworkLoadingGroup() }
    val cache = LocalRevealQueue.current
    val queue = cache?.queue
    // Lazy rows first composed after the load have nothing to wait for.
    val motion = isGlassMotionAllowed()
    val stagger = LocalShelfLoading.current
    val revealed = remember(cache) { mutableStateOf(!stagger || cache?.contains(id) == true) }
    val loading = group.pending
    // Only ready cards take a turn. A slow cover never holds up a later one.
    LaunchedEffect(loading, queue, motion) {
        if (!loading && !revealed.value && cache != null) {
            cache.queue.withLock {
                if (motion) delay(70)
                if (!group.pending) {
                    cache.mark(id)
                    revealed.value = true
                }
            }
        }
    }
    val pending = !revealed.value && (loading || queue != null)
    val opacity = animateFloatAsState(
        targetValue = if (pending) 0f else 1f,
        animationSpec = tween(if (motion) 220 else 0),
        label = "homeCardReveal",
    )
    Box(modifier) {
        CompositionLocalProvider(LocalArtworkLoadingGroup provides group) {
            Box(
                Modifier.graphicsLayer { alpha = if (!revealed.value && group.pending) 0f else opacity.value }
                    .then(if (pending) Modifier.clearAndSetSemantics {} else Modifier)
            ) {
                content()
            }
        }
        if (pending || opacity.value < 1f) {
            val overlay = if (pending) Modifier.pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent() }
            } else Modifier.clearAndSetSemantics {}
            Box(Modifier.matchParentSize().graphicsLayer { alpha = 1f - opacity.value }.then(overlay)) {
                ShimmerHost { placeholder() }
            }
        }
    }
}
