package app.n_zik.android.feature.player.components.actions

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.settings.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.blackgradientKey
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.miniQueueExpandedKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showNextSongsInPlayerKey
import app.n_zik.android.data.settings.showalbumcoverKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showsongsKey
import app.n_zik.android.data.settings.swipeUpQueueKey
import app.n_zik.android.data.settings.tapqueueKey
import app.n_zik.android.data.settings.textoutlineKey
import app.n_zik.android.data.settings.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.trackToastObstruction
import app.n_zik.android.feature.library.options.SongsNumber
import app.n_zik.android.feature.listentogether.session.guest.guestLockedAlpha
import app.n_zik.android.feature.listentogether.session.guest.rememberListenTogetherGuestLock
import app.n_zik.android.feature.player.components.artwork.opposingTextOutlineColor
import app.n_zik.android.feature.player.components.artwork.playerTextOutlineColor
import app.n_zik.android.feature.player.components.queue.LocalPlayerWhatsNextTextColor
import app.n_zik.android.feature.player.components.queue.PlayerWhatsNextAction
import app.n_zik.android.feature.player.components.queue.PlayerWhatsNextCoverSize
import app.n_zik.android.feature.player.components.queue.PlayerWhatsNextGlassSurface
import app.n_zik.android.feature.player.components.queue.PlayerWhatsNextNavigation
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.playback.controls.DisposableListener
import app.n_zik.android.playback.controls.playAtIndex
import app.n_zik.android.playback.controls.playNextFromSwipe

internal class PagerViewPort(
    private val showSongsState: MutableState<SongsNumber>,
    private val pagerState: PagerState,
): PageSize {

    override fun Density.calculateMainAxisPageSize( availableSpace: Int, pageSpacing: Int ): Int {
        val visiblePages = minOf(showSongsState.value.toInt(), pagerState.pageCount).coerceAtLeast(1)
        val totalSpacing = (visiblePages - 1) * pageSpacing
        return ((availableSpace - totalSpacing) / visiblePages).coerceAtLeast(0)
    }
}

@ExperimentalTextApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
fun BoxScope.ActionBar(
    mediaItems: List<MediaItem>,
    showQueueState: MutableState<Boolean>,
    showLyricsState: MutableState<Boolean>,
    playerActions: List<PlayerActionSlot>,
) {
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return
    if (player.currentMediaItem == null) return

    val playerBackgroundColors by rememberPreference( playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient )
    val blackGradient by rememberPreference( blackgradientKey, false )
    val showLyricsThumbnail by rememberPreference(showlyricsthumbnailKey, true)
    val showNextSongsInPlayer by rememberPreference( showNextSongsInPlayerKey, false )
    val miniQueueExpanded by rememberPreference( miniQueueExpandedKey, true )
    val tapQueue by rememberPreference( tapqueueKey, true )
    val queueTapInteraction = remember { MutableInteractionSource() }
    val transparentBackgroundActionBarPlayer by rememberPreference( transparentBackgroundPlayerActionBarKey, true )
    val widthPreset = rememberPlayerActionBarWidth(landscape = isLandscape)
    val sparseBottomActionsSpacedEvenly by rememberPreference(
        actionspacedevenlyKey, SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT,
    )
    val swipeUpQueue by rememberPreference( swipeUpQueueKey, true )
    val disableScrollingText = rememberPreference(disableScrollingTextKey, false)

    var isShowingLyrics by showLyricsState

    // Listen Together guest lock (spec-listen-together-guest-lock-hardening): stateful
    // toolbar controls (discover / loop / shuffle / radio / queue editing) are non-interactive

    // AND visibly disabled (grayed out) for a guest - the host owns those states.
    val ltGuestLocked = preview == null && rememberListenTogetherGuestLock()
    val guestLockAlpha = guestLockedAlpha(ltGuestLocked)

    val showQueuePreview = showNextSongsInPlayer && (showLyricsThumbnail || !isShowingLyrics || miniQueueExpanded)
    val actionToolbarGlass = rememberGlassSettings()
    val actionToolbarBackground = colorPalette().background2.copy(
        alpha = toolbarBackgroundAlpha(transparentBackgroundActionBarPlayer, playerBackgroundColors, blackGradient),
    )
    val actionToolbarLayout = rememberPlayerActionToolbarLayout(
        standalonePortrait = !isLandscape && !showQueuePreview,
    )
    val nativeHostHeight = if (showQueuePreview)
        90.dp + playerJoinedActionPanelExtraHeight(actionToolbarGlass) else 50.dp

    Row(
        modifier = Modifier.padding( WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).asPaddingValues() )
                           .padding(bottom = if (isLandscape) 4.dp else 0.dp)
                           .align(if (isLandscape) Alignment.BottomEnd else Alignment.BottomCenter)
                           .requiredHeight(actionToolbarLayout.hostHeight(nativeHostHeight))
                           .fillMaxWidth()
                           .trackToastObstruction()
                           .testTag("player.actionBar")
                           .queueGestures(
                               showQueuePreview, actionToolbarGlass, tapQueue, queueTapInteraction, swipeUpQueue, showQueueState,
                           ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val previewRow: @Composable () -> Unit = {
                PlayerWhatsNextGlassSurface(
                    nativeBackground = actionToolbarBackground,
                    settings = actionToolbarGlass,
                    drawSurface = false,
                    widthPreset = widthPreset,
                ) { surface ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = surface.fillMaxWidth()
                ) {
                    QueuePreview(player, mediaItems, ltGuestLocked, guestLockAlpha, disableScrollingText)
                }
                }
        }
        val toolbarRow: @Composable () -> Unit = {
            PlayerActionToolbar(playerActions, settings = actionToolbarGlass,
                layout = actionToolbarLayout, nativeBackground = actionToolbarBackground, drawSurface = !showQueuePreview,
                queueTapInteraction = queueTapInteraction.takeIf { tapQueue },
                sparseBottomActionsSpacedEvenly = sparseBottomActionsSpacedEvenly, widthPreset = widthPreset)
        }
        if (showQueuePreview) {
            JoinedPlayerActionPanel(actionToolbarLayout, isLandscape, actionToolbarGlass, actionToolbarBackground,
                previewRow, toolbarRow, queueTapInteraction.takeIf { tapQueue }, widthPreset = widthPreset)
        } else {
            PlayerActionPanel(actionToolbarLayout, isLandscape, queueTapInteraction.takeIf { tapQueue }) { toolbarRow() }
        }
    }
}

@ExperimentalTextApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
private fun RowScope.QueuePreview(
    player: Player,
    mediaItems: List<MediaItem>,
    ltGuestLocked: Boolean,
    guestLockAlpha: Float,
    disableScrollingText: State<Boolean>,
) {
    var currentIndex by remember { mutableIntStateOf( player.currentMediaItemIndex ) }
    var nextIndex by remember { mutableIntStateOf( player.nextMediaItemIndex ) }
    val pagerStateQueue = rememberPagerState( pageCount = { mediaItems.size } )

    player.DisposableListener {
        object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentIndex = player.currentMediaItemIndex
                nextIndex = player.nextMediaItemIndex
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                currentIndex = player.currentMediaItemIndex
                nextIndex = player.nextMediaItemIndex
            }
        }
    }

    // Instant update and snap when the queue itself changes
    LaunchedEffect(mediaItems) {
        val targetPage = nextIndex.coerceIn( 0, pagerStateQueue.pageCount.coerceAtLeast(1) - 1 )
        pagerStateQueue.requestScrollToPage(targetPage)
    }

    // Smooth slide when only the track skips
    LaunchedEffect( nextIndex ) {
        if (pagerStateQueue.pageCount > 0) {
            val targetPage = nextIndex.coerceIn(0, pagerStateQueue.pageCount - 1)
            pagerStateQueue.animateScrollToPage(targetPage)
        }
    }

    PlayerWhatsNextNavigation {
        val coroutine = rememberCoroutineScope()

        PlayerWhatsNextAction(
            icon = if (pagerStateQueue.currentPage > currentIndex) R.drawable.chevron_forward
                else if (pagerStateQueue.currentPage == currentIndex) R.drawable.play
                else R.drawable.chevron_back,
            onClick = {
                coroutine.launch {
                    pagerStateQueue.animateScrollToPage(currentIndex)
                }
            },
            tint = colorPalette().accent,
        )
    }

    val showSongsState = rememberPreference( showsongsKey, SongsNumber.`2` )
    val viewPort = remember {
        PagerViewPort( showSongsState, pagerStateQueue )
    }
    val palette = colorPalette()
    val measuredText = LocalPlayerWhatsNextTextColor.current
    val queueText = measuredText ?: palette.text
    val queueOutline = if (measuredText != null) opposingTextOutlineColor(measuredText, 0.65f)
        else playerTextOutlineColor(palette.isDark, 0.65f)

    HorizontalPager(
        state = pagerStateQueue,
        pageSize = viewPort,
        pageSpacing = 10.dp,
        modifier = Modifier.weight(1f)
    ) { index ->
        val mediaItemAtIndex = mediaItems.getOrNull(index) ?: return@HorizontalPager

        QueuePreviewPage(
            player, mediaItems, index, mediaItemAtIndex, queueText, queueOutline,
            disableScrollingText,
        )
    }

    if ( showSongsState.value == SongsNumber.`1` )
        IconButton(
            icon = R.drawable.trash,
            // Keyed on the effective tone, not a hardcoded white (spec-achromatic-ramp-luminance-cap)
            color = colorPalette().text,
            // Guest lock: queue editing is host-only (blocked + grayed)
            enabled = !ltGuestLocked,
            onClick = {
                player.removeMediaItem( nextIndex )
            },
            modifier = Modifier
                .weight(.07f)
                .size(40.dp)
                .padding(vertical = 7.5.dp)
                .alpha(guestLockAlpha)
        )
}

@Composable
private fun Modifier.queueGestures(
    showQueuePreview: Boolean,
    actionToolbarGlass: GlassSettings,
    tapQueue: Boolean,
    queueTapInteraction: MutableInteractionSource,
    swipeUpQueue: Boolean,
    showQueueState: MutableState<Boolean>,
): Modifier = this
    // The queue catcher owns empty-space taps only; its full-width
    // indication would cover the individual action feedback.
    .then(if (showQueuePreview) Modifier else Modifier.playerActionHostClip(actionToolbarGlass, uiRoundnessShape()))
    .playerActionQueueTap(enabled = tapQueue, interaction = queueTapInteraction) {
        showQueueState.value = true
    }
    .then(if (showQueuePreview) Modifier else
        Modifier.playerActionHostClip(actionToolbarGlass, if (isLandscape) CircleShape else uiRoundnessShape()))
    .playerActionQueueSwipe(enabled = swipeUpQueue) { showQueueState.value = true }

@ExperimentalTextApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
private fun QueuePreviewPage(
    player: Player,
    mediaItems: List<MediaItem>,
    index: Int,
    mediaItemAtIndex: MediaItem,
    queueText: Color,
    queueOutline: Color,
    disableScrollingText: State<Boolean>,
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(uiRoundnessShape()).combinedClickable(
                onClick = {
                    player.playAtIndex(index)
                },
                onLongClick = {
                    if (index < mediaItems.size) player.playNextFromSwipe(mediaItemAtIndex)
                }
            )
    ) {
        val showAlbumCover by rememberPreference( showalbumcoverKey, true )
        if ( showAlbumCover )
            Box( Modifier.align(Alignment.CenterVertically) ) {
                val artworkShape = thumbnailShape()
                ImageCacheFactory.Thumbnail(
                    shape = artworkShape,
                    thumbnailUrl = mediaItemAtIndex.mediaMetadata
                                                   .artworkUri
                                                   .toString(),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(end = 5.dp)
                        .clip(artworkShape)
                        .size(PlayerWhatsNextCoverSize)
                )
            }

        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .height(40.dp)
                .fillMaxWidth()
        ) {
            val textOutline by rememberPreference( textoutlineKey, false )

            val titleText by remember {
                derivedStateOf { queueCaption(mediaItemAtIndex.mediaMetadata.title) }
            }
            QueueCaption(titleText, queueText, queueOutline, textOutline, disableScrollingText)
            val artistsText by remember {
                derivedStateOf { queueCaption(mediaItemAtIndex.mediaMetadata.artist) }
            }
            QueueCaption(artistsText, queueText, queueOutline, textOutline, disableScrollingText)
        }
    }
}

@ExperimentalTextApi
@ExperimentalAnimationApi
@UnstableApi
@Composable
private fun QueueCaption(
    text: String,
    queueText: Color,
    queueOutline: Color,
    textOutline: Boolean,
    disableScrollingText: State<Boolean>,
) {
    Box {
        BasicText(
            text = text,
            style = TextStyle(
                color = queueText,
                fontSize = typography().xxxs.semiBold.fontSize,
            ),
            maxLines = 1,
            modifier = Modifier.conditional(!disableScrollingText.value) { basicMarquee() }
        )
        BasicText(
            text = text,
            style = TextStyle(
                drawStyle = Stroke(
                    width = 0.25f,
                    join = StrokeJoin.Round
                ),
                // Keyed on the effective tone, not the mode (spec-achromatic-ramp-luminance-cap)
                color = if (!textOutline) Color.Transparent
                else queueOutline,
                fontSize = typography().xxxs.semiBold.fontSize,
            ),
            maxLines = 1,
            modifier = Modifier.conditional(!disableScrollingText.value) { basicMarquee() }
        )
    }
}

private fun queueCaption(text: CharSequence?): String =
    cleanPrefix(text?.toString() ?: "").let { if (it == "null") "" else it }

private fun toolbarBackgroundAlpha(
    transparent: Boolean,
    background: PlayerBackgroundColors,
    blackGradient: Boolean,
): Float {
    return if (transparent ||
        (background == PlayerBackgroundColors.CoverColorGradient ||
            background == PlayerBackgroundColors.ThemeColorGradient) && blackGradient) 0f else .7f
}
