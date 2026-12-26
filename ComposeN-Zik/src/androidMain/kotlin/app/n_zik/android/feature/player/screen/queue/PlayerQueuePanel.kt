package app.n_zik.android.feature.player.screen.queue

import androidx.compose.animation.core.AnimationVector1D
import androidx.activity.compose.BackHandler
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.policy.FullGlassOpticsProgress
import app.n_zik.android.design.glass.policy.LocalGlassOpticsEnabled
import app.n_zik.android.design.glass.policy.LocalGlassOpticsTransitionProgress
import app.n_zik.android.design.glass.policy.LocalGlassUnderlayCovered
import app.n_zik.android.design.glass.queue.GlassQueuePanel
import app.n_zik.android.design.glass.queue.LocalQueuePlayerBackdrop
import app.n_zik.android.design.glass.queue.NativeQueueRows
import app.n_zik.android.design.glass.queue.glassQueuePanelBackground
import app.n_zik.android.design.menu.sheet.MenuDragHandleBar
import app.n_zik.android.feature.player.components.queue.queuePanelAtExpandedEndpoint
import app.n_zik.android.feature.player.components.queue.queuePanelDragHandle
import app.n_zik.android.feature.player.components.queue.rememberPlayerQueueBackdrop
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.feature.player.options.QueueType
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.topUiRoundnessShape

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Composable
internal fun BoxScope.PlayerQueuePanel(
    navController: NavController,
    showQueueState: MutableState<Boolean>,
    visibleState: MutableState<Boolean>,
    fullyCoveringState: MutableState<Boolean>,
    queueLoopState: MutableState<QueueLoopType>,
    queueType: QueueType,
    backdrop: Backdrop,
    inheritedOpticsEnabled: Boolean,
    inheritedUnderlayCovered: Boolean,
    preview: Boolean,
    onDiscoverClick: () -> Unit,
    onClosePlayer: () -> Unit,
) {
    var showQueue by showQueueState
    var isQueuePanelVisible by visibleState
    var isQueueFullyCovering by fullyCoveringState
    // Inline resizable queue panel
    val queuePanelHeightFraction = rememberQueueHeight(showQueue, visibleState, preview)

    if (isQueuePanelVisible) {
        val queueUnderlay = rememberPlayerQueueBackdrop(backdrop) {
            queuePanelHeightFraction.value
        }
        // The queue is the foreground surface; a global modal still covers it.
        CompositionLocalProvider(
            LocalGlassOpticsEnabled provides inheritedOpticsEnabled,
            LocalGlassUnderlayCovered provides inheritedUnderlayCovered,
            LocalGlassOpticsTransitionProgress provides FullGlassOpticsProgress,
            LocalQueuePlayerBackdrop provides queueUnderlay,
        ) {
            QueueSurface(
                navController, queueLoopState, queueType, queuePanelHeightFraction,
                onDismiss = { showQueue = false },
                onCoverageChange = { isQueueFullyCovering = it },
                onDiscoverClick = onDiscoverClick,
                onDestinationOpened = onClosePlayer,
                onShowPlayer = { showQueue = false },
            ) {
                MenuDragHandleBar(color = colorPalette().textSecondary)
            }
        }
    }
}

@Composable
internal fun rememberQueueHeight(
    showQueue: Boolean,
    visibleState: MutableState<Boolean>,
    preview: Boolean = false,
): Animatable<Float, AnimationVector1D> {
    val queuePanelHeightFraction = remember { Animatable(0f) }
    var isQueuePanelVisible by visibleState

    LaunchedEffect(showQueue) {
        if (showQueue) {
            isQueuePanelVisible = true
            queuePanelHeightFraction.snapTo(0f)
            queuePanelHeightFraction.animateTo(
                targetValue = if (preview) 0.91f else 0.65f,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = 300f)
            )
        } else if (isQueuePanelVisible) {
            queuePanelHeightFraction.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 200, easing = LinearOutSlowInEasing)
            )
            isQueuePanelVisible = false
        }
    }
    return queuePanelHeightFraction
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Composable
internal fun BoxScope.QueueSurface(
    navController: NavController,
    queueLoopState: MutableState<QueueLoopType>,
    queueType: QueueType,
    queuePanelHeightFraction: Animatable<Float, AnimationVector1D>,
    onDismiss: () -> Unit,
    onCoverageChange: (Boolean) -> Unit,
    onDiscoverClick: () -> Unit,
    onDestinationOpened: () -> Unit,
    onShowPlayer: () -> Unit,
    handle: @Composable () -> Unit,
) {
    val queuePanelCoroutineScope = rememberCoroutineScope()
    BackHandler { onDismiss() }

    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.roundToPx() }
    val statusBarTopPx = with(density) {
        WindowInsets.systemBars
            .only(WindowInsetsSides.Top)
            .asPaddingValues()
            .calculateTopPadding()
            .roundToPx()
    }
    val maxFraction = ((screenHeightPx - statusBarTopPx).toFloat() / screenHeightPx).coerceAtMost(1f)

    // Scrim — read fraction inside graphicsLayer to avoid recomposition
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = (queuePanelHeightFraction.value / 0.65f).coerceIn(0f, 1f) * 0.5f
            }
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
    )

    // Queue panel — height controlled via Modifier.layout to avoid recomposition
    val queuePanelBackground = if (queueType == QueueType.Modern) Color.Transparent else colorPalette().background2
    GlassQueuePanel(
        panelBackgroundColor = queuePanelBackground,
        panelShape = topUiRoundnessShape(),
        modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .layout { measurable, constraints ->
                // Read fraction in LAYOUT phase (not composition) → no recomposition
                val f = queuePanelHeightFraction.value.coerceIn(0.01f, 1f)
                val panelHeight = (constraints.maxHeight * f).toInt().coerceAtLeast(1)
                onCoverageChange(
                        queuePanelAtExpandedEndpoint(panelHeight, constraints.maxHeight, maxFraction, queuePanelBackground.alpha)
                    )
                val placeable = measurable.measure(
                    constraints.copy(minHeight = panelHeight, maxHeight = panelHeight)
                )
                layout(placeable.width, panelHeight) {
                    placeable.placeRelative(0, 0)
                }
            }
            .clip(topUiRoundnessShape())
            .glassQueuePanelBackground(queuePanelBackground, topUiRoundnessShape())
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal).union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                ))
    ) {
        // Queue content - padding top for drag handle
        Box(
            modifier = Modifier
                .padding(top = 48.dp)
        ) {
            NativeQueueRows {
                val dismissQueue: (QueueLoopType) -> Unit = {
                    queueLoopState.value = it
                    onDismiss()
                }
                Queue(
                    navController = navController,
                    onSearchOpened = {
                        queuePanelCoroutineScope.launch {
                            queuePanelHeightFraction.animateTo(
                                maxFraction,
                                spring(dampingRatio = 0.8f, stiffness = 300f),
                            )
                        }
                    },
                    onDismiss = dismissQueue,
                    onDiscoverClick = onDiscoverClick,
                    onDestinationOpened = {
                        dismissQueue(it)
                        onDestinationOpened()
                    },
                )
            }
        }

        // Drag handle - overlays at top
        val handleAlpha = if (queueType == QueueType.Modern) 0.5f else 1f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .align(Alignment.TopCenter)
                .clip(topUiRoundnessShape())
                .background(colorPalette().background0.copy(alpha = handleAlpha))
                .queuePanelDragHandle(
                    queuePanelHeightFraction, maxFraction, screenHeightPx, queuePanelCoroutineScope,
                ) {
                    onDismiss()
                },
            contentAlignment = Alignment.Center
        ) {
            handle()
        }

        // QueueToolBar at bottom of panel — slides down and fades out when closing
        QueueToolBar(
            onShowPlayer = onShowPlayer,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    val toolbarProgress = ((queuePanelHeightFraction.value - 0.55f) / 0.1f).coerceIn(0f, 1f)
                    translationY = with(density) { (1f - toolbarProgress) * 100.dp.toPx() }
                    alpha = toolbarProgress
                }
        )
    }
}
