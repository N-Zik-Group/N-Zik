package app.n_zik.android.feature.home.screen.loading

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.n_zik.android.core.coil.request.ArtworkLoadingGroup
import app.n_zik.android.core.coil.request.LocalArtworkLoadingGroup
import app.n_zik.android.design.loading.ShimmerHost
import app.n_zik.android.design.loading.rememberShimmerAlpha
import app.n_zik.android.design.loading.shimmerMotionEnabled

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

/** Observe data changes above lazy composition so scrolling into cached rows never starts a reveal. */
@Composable
internal fun shelfResponseArrived(value: Any?): Boolean {
    val previous = remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (previous.value != value) {
            withFrameNanos { }
            previous.value = value
        }
    }
    return previous.value != value
}

private val LocalShelfAlpha = compositionLocalOf<State<Float>?> { null }

/** Transfer a visible slot to its card at the current opacity, even on a partial response. */
@Composable
internal fun ShelfSlots(
    pending: Boolean,
    empty: Boolean,
    sharedAlpha: State<Float>? = null,
    content: @Composable (showPlaceholder: Boolean) -> Unit,
) {
    val alpha = sharedAlpha ?: rememberShimmerAlpha(pending)
    val visible = remember(alpha) { derivedStateOf { alpha.value > 0f } }
    val replacing = homeRevealPending(pending)
    CompositionLocalProvider(
        LocalShelfAlpha provides alpha,
        LocalShelfLoading provides (replacing && !pending || LocalShelfLoading.current),
    ) {
        if (pending || !empty || visible.value) content(pending || empty)
    }
}

@Composable
internal fun ShelfPlaceholder(content: @Composable () -> Unit) {
    val opacity = LocalShelfAlpha.current
    Box(Modifier.graphicsLayer { alpha = opacity?.value ?: 1f }.clearAndSetSemantics {}) {
        ShimmerHost { content() }
    }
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
    val motion = shimmerMotionEnabled()
    val stagger = LocalShelfLoading.current
    val revealed = remember(cache) { mutableStateOf(!stagger || cache?.contains(id) == true) }
    val loading = group.pending
    // Only ready cards take a turn. A slow cover never holds up a later one.
    LaunchedEffect(loading, queue, motion) {
        revealShelfItem(id, loading, revealed, cache, motion, group)
    }
    val pending = !revealed.value && (loading || queue != null)
    val slot = LocalShelfAlpha.current
    val initialAlpha = remember(cache) { if (pending) slot?.value ?: 0f else 0f }
    val opacity = rememberShimmerAlpha(pending, initialAlpha)
    val exitStart = remember(pending, opacity) { opacity.value }
    val fading = remember(opacity) { derivedStateOf { opacity.value > 0f } }
    Box(modifier) {
        CompositionLocalProvider(LocalArtworkLoadingGroup provides group) {
            Box(
                Modifier.graphicsLayer {
                    alpha = when {
                        pending || !revealed.value && group.pending -> 0f
                        exitStart <= 0f -> 1f
                        else -> (1f - 2f * opacity.value / exitStart).coerceIn(0f, 1f)
                    }
                }.then(if (pending) Modifier.clearAndSetSemantics {} else Modifier)
            ) {
                content()
            }
        }
        if (pending || fading.value) {
            PendingShelfCover(pending, opacity, exitStart, placeholder)
        }
    }
}

private suspend fun revealShelfItem(
    id: Any,
    loading: Boolean,
    revealed: MutableState<Boolean>,
    cache: ShelfReveals?,
    motion: Boolean,
    group: ArtworkLoadingGroup,
) {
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

@Composable
private fun BoxScope.PendingShelfCover(
    pending: Boolean,
    opacity: State<Float>,
    exitStart: Float,
    placeholder: @Composable () -> Unit,
) {
    val overlay = if (pending) Modifier.pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent() }
    } else Modifier
    Box(Modifier.matchParentSize().graphicsLayer {
        alpha = if (pending) opacity.value else (2f * opacity.value - exitStart).coerceAtLeast(0f)
    }.then(overlay).clearAndSetSemantics {}) {
        ShimmerHost { placeholder() }
    }
}
