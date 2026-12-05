package app.n_zik.android.themed.n_zik.screen.player

import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.listentogether.guestLockedAlpha
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import app.n_zik.android.R
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.cleanPrefix
import app.n_zik.android.colorPalette
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.enums.SongsNumber
import app.n_zik.android.typography
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.player.rememberPlayerActionToolbarLayout
import app.n_zik.android.components.player.rememberPlayerActionBarWidth
import app.n_zik.android.components.player.playerActionQueueTap
import app.n_zik.android.components.player.playerActionQueueSwipe
import app.n_zik.android.components.player.playerActionHostClip
import app.n_zik.android.components.player.PlayerWhatsNextGlassSurface
import app.n_zik.android.components.player.playerJoinedActionPanelExtraHeight
import app.n_zik.android.components.player.PlayerWhatsNextNavigation
import app.n_zik.android.components.player.PlayerWhatsNextAction
import app.n_zik.android.components.player.PlayerWhatsNextCoverSize
import app.n_zik.android.components.player.PlayerActionSlot
import app.n_zik.android.components.player.PlayerActionToolbar
import app.n_zik.android.components.player.PlayerActionPanel
import app.n_zik.android.components.player.JoinedPlayerActionPanel
import app.n_zik.android.components.player.playerTextOutlineColor
import app.n_zik.android.components.player.LocalPlayerWhatsNextTextColor
import app.n_zik.android.components.player.opposingTextOutlineColor
import app.n_zik.android.utils.DisposableListener
import app.n_zik.android.utils.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.utils.actionspacedevenlyKey
import app.n_zik.android.utils.addNext
import app.n_zik.android.utils.blackgradientKey
import app.n_zik.android.utils.conditional
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.miniQueueExpandedKey
import app.n_zik.android.utils.playAtIndex
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.showNextSongsInPlayerKey
import app.n_zik.android.utils.showalbumcoverKey
import app.n_zik.android.utils.showlyricsthumbnailKey
import app.n_zik.android.utils.showsongsKey
import app.n_zik.android.utils.swipeUpQueueKey
import app.n_zik.android.utils.tapqueueKey
import app.n_zik.android.utils.textoutlineKey
import app.n_zik.android.utils.transparentBackgroundPlayerActionBarKey
import kotlinx.coroutines.launch
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.utils.Toaster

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
    val disableScrollingText by rememberPreference( disableScrollingTextKey, false )

    var showQueue by showQueueState
    var isShowingLyrics by showLyricsState

    // Listen Together guest lock (spec-listen-together-guest-lock-hardening): stateful
    // toolbar controls (discover / loop / shuffle / radio / queue editing) are non-interactive

    // AND visibly disabled (grayed out) for a guest — the host owns those states.
    val ltGuestLocked = preview == null && rememberListenTogetherGuestLock()
    val guestLockAlpha = guestLockedAlpha(ltGuestLocked)

    val showQueuePreview = showNextSongsInPlayer && (showLyricsThumbnail || !isShowingLyrics || miniQueueExpanded)
    val actionToolbarGlass = rememberGlassSettings()
    val actionToolbarBackground = colorPalette().background2.copy(
        alpha = if (transparentBackgroundActionBarPlayer ||
            (playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient ||
                playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient) && blackGradient) 0f else .7f)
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
                           .testTag("player.actionBar")
                           // The queue catcher owns empty-space taps only; its full-width
                           // indication would cover the individual action feedback.
                           .then(if (showQueuePreview) Modifier else Modifier.playerActionHostClip(actionToolbarGlass, uiRoundnessShape()))
                           .playerActionQueueTap(enabled = tapQueue, interaction = queueTapInteraction) {
                               showQueue = true
                           }
                           .then(if (showQueuePreview) Modifier else
                               Modifier.playerActionHostClip(actionToolbarGlass, if (isLandscape) CircleShape else uiRoundnessShape()))
                           .playerActionQueueSwipe(enabled = swipeUpQueue) { showQueue = true },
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

                        Row(
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .clip(uiRoundnessShape()).combinedClickable(
                                    onClick = {
                                        player.playAtIndex(index)
                                    },
                                    onLongClick = {
                                        if ( index < mediaItems.size ) {
                                            // Guest lock: addNext is a queue op — the central guard
                                            // blocks it (and toasts); the fake "added next" toast

                                            // must not fire for a blocked attempt.
                                            player.addNext( mediaItemAtIndex )
                                            if ( !ltGuestLocked ) Toaster.s( R.string.player_queue_added_next_message )
                                        }
                                    }
                                )
                        ) {
                            val showAlbumCover by rememberPreference( showalbumcoverKey, true )
                            if ( showAlbumCover )
                                Box( Modifier.align(Alignment.CenterVertically) ) {
                                    ImageCacheFactory.Thumbnail(
                                        shape = uiRoundnessShape(),
                                        thumbnailUrl = mediaItemAtIndex.mediaMetadata
                                                                       .artworkUri
                                                                       .toString(),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .padding(end = 5.dp)
                                            .clip(uiRoundnessShape())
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

                                //<editor-fold defaultstate="collapsed" desc="Title">
                                Box {
                                    val titleText by remember {
                                        derivedStateOf {
                                            cleanPrefix( mediaItemAtIndex.mediaMetadata.title?.toString() ?: "" ).let { if (it == "null") "" else it }
                                        }
                                    }

                                    BasicText(
                                        text = titleText,
                                        style = TextStyle(
                                            color = queueText,
                                            fontSize = typography().xxxs.semiBold.fontSize,
                                        ),
                                        maxLines = 1,
                                        modifier = Modifier.conditional(!disableScrollingText) { basicMarquee() }
                                    )
                                    BasicText(
                                        text = titleText,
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
                                        modifier = Modifier.conditional(!disableScrollingText) { basicMarquee() }
                                    )
                                }
                                //</editor-fold>
                                //<editor-fold defaultstate="collapsed" desc="Artists">
                                Box {
                                    val artistsText by remember {
                                        derivedStateOf {
                                            cleanPrefix( mediaItemAtIndex.mediaMetadata.artist?.toString() ?: "" ).let { if (it == "null") "" else it }
                                        }
                                    }

                                    BasicText(
                                        text = artistsText,
                                        style = TextStyle(
                                            color = queueText,
                                            fontSize = typography().xxxs.semiBold.fontSize,
                                        ),
                                        maxLines = 1,
                                        modifier = Modifier.conditional(!disableScrollingText) { basicMarquee() }
                                    )
                                    BasicText(
                                        text = artistsText,
                                        style = TextStyle(
                                            drawStyle = Stroke(
                                                width = 0.25f,
                                                join = StrokeJoin.Round
                                            ),
                                            // Keyed on the effective tone, not the mode (spec-achromatic-ramp-luminance-cap)
                                            color = if ( !textOutline ) Color.Transparent
                                            else queueOutline,
                                            fontSize = typography().xxxs.semiBold.fontSize,
                                        ),
                                        maxLines = 1,
                                        modifier = Modifier.conditional( !disableScrollingText ) { basicMarquee() }
                                    )
                                }
                                //</editor-fold>
                            }
                        }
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
