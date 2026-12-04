package app.n_zik.android.themed.n_zik.screen.player

import app.n_zik.android.utils.effectRotationDefault
import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.components.tab.toggleExplicitRadio
import app.n_zik.android.listentogether.guestLockedAlpha
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.utils.playerActionBarButtonOrderKey

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.cleanPrefix
import app.n_zik.android.colorPalette
import app.n_zik.android.components.ui.screens.player.LocalQueueSmartShuffle
import app.n_zik.android.components.ui.screens.player.showPlayerSmartShuffle
import app.n_zik.android.utils.showButtonPlayerSmartShuffleKey
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.enums.PlayerType
import app.n_zik.android.enums.QueueLoopType
import app.n_zik.android.enums.SongsNumber
import app.n_zik.android.typography
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.components.discoverButtonIconRes
import app.n_zik.android.components.radioButtonIcon
import app.n_zik.android.components.shuffleButtonIcon
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.components.menu.player.PlayerMenu
import app.n_zik.android.components.menu.player.PlayerStatsMenuControl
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
import app.n_zik.android.components.player.PlayerBottomActionCellHeight
import app.n_zik.android.components.player.PlayerWhatsNextCoverSize
import app.n_zik.android.components.player.PlayerActionSlot
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.components.player.PlayerActionToolbar
import app.n_zik.android.components.player.PlayerActionPanel
import app.n_zik.android.components.player.JoinedPlayerActionPanel
import app.n_zik.android.components.player.PlayerActionIcon
import app.n_zik.android.components.player.rememberPlayerSkipAvailability
import app.n_zik.android.components.player.PlayerDownloadAction
import app.n_zik.android.components.player.playerDownloadActionEnabled
import app.n_zik.android.components.player.playerDownloadActionVisible
import app.n_zik.android.components.player.playerTextOutlineColor
import app.n_zik.android.components.player.LocalPlayerWhatsNextTextColor
import app.n_zik.android.components.player.opposingTextOutlineColor
import app.n_zik.android.utils.DisposableListener
import app.n_zik.android.utils.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.utils.actionspacedevenlyKey
import app.n_zik.android.utils.addNext
import app.n_zik.android.utils.autoLoadSongsInQueueKey
import app.n_zik.android.utils.blackgradientKey
import app.n_zik.android.utils.conditional
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.effectRotationKey
import app.n_zik.android.utils.expandedplayertoggleKey
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.utils.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.utils.getDownloadState
import app.n_zik.android.utils.isNetworkAvailableComposable
import app.n_zik.android.utils.isStreamingCached
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.manageDownload
import app.n_zik.android.utils.miniQueueExpandedKey
import app.n_zik.android.utils.playAtIndex
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.playerTypeKey
import app.n_zik.android.utils.playlistindicatorKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold
import app.n_zik.android.utils.showButtonPlayerAddToPlaylistKey
import app.n_zik.android.utils.showButtonPlayerArrowKey
import app.n_zik.android.utils.showButtonPlayerDiscoverKey
import app.n_zik.android.utils.showButtonPlayerDownloadKey
import app.n_zik.android.utils.showButtonPlayerLoopKey
import app.n_zik.android.utils.showButtonPlayerMenuKey
import app.n_zik.android.utils.showButtonPlayerLyricsKey
import app.n_zik.android.utils.showButtonPlayerShuffleKey
import app.n_zik.android.utils.showButtonPlayerSleepTimerKey
import app.n_zik.android.utils.showButtonPlayerStartRadioKey
import app.n_zik.android.utils.showButtonPlayerSystemEqualizerKey
import app.n_zik.android.utils.showNextSongsInPlayerKey
import app.n_zik.android.utils.showalbumcoverKey
import app.n_zik.android.utils.showlyricsthumbnailKey
import app.n_zik.android.utils.showsongsKey
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.shuffleQueue
import app.n_zik.android.utils.showTopActionsBarKey
import app.n_zik.android.utils.swipeUpQueueKey
import app.n_zik.android.utils.tapqueueKey
import app.n_zik.android.utils.textoutlineKey
import app.n_zik.android.utils.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.utils.visualizerEnabledKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.utils.Toaster
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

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






@OptIn(ExperimentalTextApi::class, ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun playerActionBarActions(
    navController: NavController,
    mediaItem: MediaItem,
    showQueueState: MutableState<Boolean>,
    rotateState: MutableState<Boolean>,
    showVisualizerState: MutableState<Boolean>,
    showSleepTimerState: MutableState<Boolean>,
    showLyricsState: MutableState<Boolean>,
    discoverState: MutableState<Boolean>,
    queueLoopState: MutableState<QueueLoopType>,
    expandPlayerState: MutableState<Boolean>,
    onDismiss: () -> Unit,
    statsMenuControl: State<PlayerStatsMenuControl?>?,
    topActionIds: Set<String>,
    showBottomMenu: Boolean,
    bottomAudioVideo: (@Composable () -> Unit)?,
): List<PlayerActionSlot> {
    val context = LocalContext.current
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val player = preview?.player ?: binder?.player ?: return emptyList()
    val menuState = LocalMenuState.current
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    val ltGuestLocked = preview == null && rememberListenTogetherGuestLock()
    val guestLockAlpha = guestLockedAlpha(ltGuestLocked)
    val offlineMode by OfflineMode.rememberEnabled()
    var isShowingVisualizer by showVisualizerState
    var isShowingLyrics by showLyricsState
    var showQueue by showQueueState
    val buttonOrderSerialized by rememberPreference( playerActionBarButtonOrderKey, "" )
    val buttonOrder = remember(buttonOrderSerialized) { resolvePlayerActionBarOrder(buttonOrderSerialized) }
    val playerActions = mutableListOf<PlayerActionSlot>()
    buttonOrder.forEach { buttonId ->
        key(buttonId) {
            val placedAtTop = buttonId in topActionIds
            when (buttonId) {
                "discover" -> {
                    val showButtonPlayerDiscover by rememberPreference( showButtonPlayerDiscoverKey, false )
                    val isAutoFillEnabled by rememberPreference(autoLoadSongsInQueueKey, true)
                    if ((placedAtTop || showButtonPlayerDiscover) && !offlineMode) {
                        var discoverIsEnabled by discoverState
                        val isDiscoverClickable = binder != null && (binder.isRadioActive || isAutoFillEnabled)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                // Issue #866 (gh-866): state icon — discover_stop while
                                // discover mode is ON (the state change is the feedback).
                                icon = discoverButtonIconRes(discoverIsEnabled),
                                color = if (discoverIsEnabled && isDiscoverClickable) colorPalette().accent else Color.Gray,
                                // Guest lock: Discover is a stateful ON/OFF control owned by the
                                // host — blocked in NZikRadio.toggleDiscover + grayed here
                                enabled = !ltGuestLocked && isDiscoverClickable,
                                contentDescription = stringResource(R.string.queue_discover_title),
                                onClick = { binder?.service?.toggleDiscover() },
                                onLongClick = { Toaster.i(R.string.queue_discover_description) },
                                modifier = Modifier
                                    .size(24.dp)
                                    .alpha(if (isDiscoverClickable) 1f else 0.4f)
                                    .alpha(guestLockAlpha)
                            )
                        })
                    }
                }
                "download" -> {
                    val showButtonPlayerDownload by rememberPreference( showButtonPlayerDownloadKey, true )
                    if ((placedAtTop || showButtonPlayerDownload) && !mediaItem.isLocal) {
                        val state = getDownloadState(mediaItem.mediaId)
                        val online = !offlineMode && (preview != null || isNetworkAvailableComposable())
                        val cached = !online && state == DOWNLOAD_STATE_ABSENT && isStreamingCached(binder, mediaItem.mediaId)
                        if (playerDownloadActionVisible(state, offlineMode, cached)) {
                            playerActions.add(PlayerActionSlot(buttonId) {
                                val isDownloaded = state == Download.STATE_COMPLETED
                                PlayerDownloadAction(
                                    icon = if (isDownloaded) R.drawable.downloaded else R.drawable.download,
                                    color = if (isDownloaded) colorPalette().accent else Color.Gray,
                                    downloadState = state,
                                    mediaId = mediaItem.mediaId,
                                    enabled = playerDownloadActionEnabled(state, online, canCancelActive = true, cached = cached),
                                    onClick = { manageDownload(context, mediaItem, isDownloaded) },
                                    onCancelButtonClicked = { manageDownload(context, mediaItem, true) },
                                    modifier = Modifier.size(24.dp),
                                )
                            })
                        }
                    }
                }
                "add_to_playlist" -> {
                    val showButtonPlayerAddToPlaylist by rememberPreference( showButtonPlayerAddToPlaylistKey, true )
                    if (placedAtTop || showButtonPlayerAddToPlaylist) {
                        val showPlaylistIndicator by rememberPreference( playlistindicatorKey, false )
                        val isSongMappedToPlaylist by remember( mediaItem.mediaId ) {
                            if (preview != null) flowOf(false) else Database.songPlaylistMapTable.isMapped( mediaItem.mediaId )
                        }.collectAsStateWithLifecycle(false, context = NzikDispatchers.DATA)
                        val picker = PlaylistsMenu.forSong(mediaItem, navController, onDismiss)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            val color = colorPalette()
                            PlayerActionIcon(
                                icon = picker.iconId,
                                contentDescription = picker.menuIconTitle,
                                color = if (isSongMappedToPlaylist && showPlaylistIndicator) Color.White else color.accent,
                                onClick = picker::openMenu,
                                modifier = Modifier
                                    .size(24.dp)
                                    .conditional(isSongMappedToPlaylist && showPlaylistIndicator) {
                                        background(color.accent, CircleShape).padding(all = 5.dp)
                                    }
                            )
                        })
                    }
                }
                "loop" -> {
                    val showButtonPlayerLoop by rememberPreference( showButtonPlayerLoopKey, false )
                    if (placedAtTop || showButtonPlayerLoop) {
                        var queueLoopType by queueLoopState
                        val effectRotationEnabled by rememberPreference( effectRotationKey, effectRotationDefault )
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = queueLoopType.iconId,
                                contentDescription = stringResource(R.string.player_action_repeat),
                                color = colorPalette().accent,
                                // Guest lock: repeat "loop" is a stateful control owned by the
                                // host — the preference write is blocked (the service applies

                                // it to the raw player) + the button is grayed
                                enabled = !ltGuestLocked,
                                onClick = {
                                    if ( !ltGuestLocked ) {
                                        queueLoopType = queueLoopType.next()
                                        if (effectRotationEnabled)
                                            rotateState.value = !rotateState.value
                                    }
                                },
                                modifier = Modifier
                                    .size( 24.dp )
                                    .alpha(guestLockAlpha)
                            )
                        })
                    }
                }
                "shuffle" -> {
                    val showButtonPlayerShuffle by rememberPreference( showButtonPlayerShuffleKey, true )
                    if (placedAtTop || showButtonPlayerShuffle)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            val availability by rememberPlayerSkipAvailability(player)
                            val enabled = !ltGuestLocked && availability.shuffle
                            PlayerActionIcon(
                                // Issue #866 (gh-866): app-wide shuffle confirmation flash (shuffle_ok ~1 s).
                                icon = shuffleButtonIcon(),
                                contentDescription = stringResource(R.string.player_action_shuffle),
                                color = colorPalette().accent,
                                enabled = enabled,
                                onClick = {
                                    if (enabled && player.shuffleQueue()) binder?.triggerShuffleOkFlash()
                                },
                                modifier = Modifier
                                    .size( 24.dp )
                                    .alpha(guestLockedAlpha(!enabled))
                            )
                        })
                }
                "smart_shuffle" -> {
                    val smartShuffle = LocalQueueSmartShuffle.current.takeIf { preview == null }
                    val showSmartShuffle by rememberPreference(showButtonPlayerSmartShuffleKey, false)
                    val label = stringResource(R.string.recommendations_action_smart_shuffle)
                    if ((placedAtTop || showSmartShuffle) && (preview != null || mediaItem.showPlayerSmartShuffle(smartShuffle != null))) {
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.smart_shuffle,
                                color = when {
                                    smartShuffle?.active == true -> colorPalette().accent
                                    smartShuffle?.loading == true -> colorPalette().text
                                    else -> colorPalette().textDisabled
                                },
                                enabled = !ltGuestLocked && smartShuffle?.enabled == true,
                                onClick = { smartShuffle?.toggle?.invoke() },
                                modifier = Modifier.size(24.dp),
                                contentDescription = label,
                                loading = smartShuffle?.loading == true && preview == null,
                                selected = smartShuffle?.active ?: false,
                            )
                        })
                    }
                }
                "lyrics" -> {
                    val showButtonPlayerLyrics by rememberPreference( showButtonPlayerLyricsKey, true )
                    if (placedAtTop || showButtonPlayerLyrics)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.song_lyrics,
                                contentDescription = stringResource(R.string.lyrics_title),
                                color = if ( isShowingLyrics ) colorPalette().accent else Color.Gray,
                                enabled = true,
                                onClick = {
                                    if( isShowingVisualizer )
                                        isShowingVisualizer = !isShowingVisualizer
                                    isShowingLyrics = !isShowingLyrics
                                },
                                modifier = Modifier.size( 24.dp )
                            )
                        })
                }
                "expanded_player" -> {
                    val playerType by rememberPreference( playerTypeKey, PlayerType.Essential )
                    val showThumbnail by rememberPreference( showthumbnailKey, true )
                    if (!isLandscape || ((playerType == PlayerType.Essential) && !showThumbnail)) {
                        val expandedPlayerToggle by rememberPreference( expandedplayertoggleKey, false )
                        var expandedPlayer by expandPlayerState
                        // The "show on thumbnail" toggles must not hide the expand button.
                        if (placedAtTop || expandedPlayerToggle)
                            playerActions.add(PlayerActionSlot(buttonId, nativeHeight = 20.dp) {
                            PlayerActionIcon(
                                    icon = R.drawable.maximize,
                                    contentDescription = stringResource(R.string.settings_player_expanded_label),
                                    // Inverted: the player reads as expanded while the persisted
                                    // state is false, so the button lights up when it is NOT set.
                                    color = if ( expandedPlayer ) Color.Gray else colorPalette().accent,
                                    onClick = {
                                        expandedPlayer = !expandedPlayer
                                    },
                                    modifier = Modifier.size( 20.dp )
                                )
                        })
                    }
                }
                "sleep_timer" -> {
                    val showButtonPlayerSleepTimer by rememberPreference( showButtonPlayerSleepTimerKey, false )
                    if (placedAtTop || showButtonPlayerSleepTimer) {
                        val sleepTimerMillisLeft: Long? by
                            (binder?.sleepTimerMillisLeft ?: flowOf(null)).collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.sleep,
                                contentDescription = stringResource(R.string.player_mini_button_sleep_timer),
                                color = if (ltGuestLocked) colorPalette().textDisabled
                                    else if (sleepTimerMillisLeft != null) colorPalette().accent
                                    else Color.Gray,
                                // Guest lock: the sleep timer auto-stops the app — a session-level
                                // control, grayed + disabled for a guest

                                // (spec-listen-together-guest-lock-hardening).
                                enabled = !ltGuestLocked,
                                onClick = {
                                    if (ltGuestLocked) return@PlayerActionIcon
                                    showSleepTimerState.value = true
                                },
                                modifier = Modifier.size( 24.dp ).alpha(guestLockAlpha)
                            )
                        })
                    }
                }
                "visualizer" -> {
                    val visualizerEnabled by rememberPreference( visualizerEnabledKey, false )
                    if (placedAtTop || visualizerEnabled)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.sound_effect,
                                contentDescription = stringResource(R.string.player_mini_button_visualizer),
                                enabled = visualizerEnabled,
                                selected = visualizerEnabled && isShowingVisualizer,
                                color = if (visualizerEnabled && isShowingVisualizer) colorPalette().accent else Color.Gray,
                                onClick = {
                                    if (isShowingLyrics)
                                        isShowingLyrics = !isShowingLyrics
                                    isShowingVisualizer = !isShowingVisualizer
                                },
                                modifier = Modifier.size( 24.dp )
                            )
                        })
                }
                "equalizer" -> {
                    val showButtonPlayerSystemEqualizer by rememberPreference( showButtonPlayerSystemEqualizerKey, false )
                    if (placedAtTop || showButtonPlayerSystemEqualizer) {
                        val activityResultLauncher =
                            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
                        playerActions.add(PlayerActionSlot(buttonId, nativeHeight = 20.dp) {
                            PlayerActionIcon(
                                icon = R.drawable.equalizer,
                                contentDescription = stringResource(R.string.settings_audio_equalizer_label),
                                color = colorPalette().accent,
                                onClick = {
                                    try {
                                        activityResultLauncher.launch(
                                            Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                                putExtra(
                                                    AudioEffect.EXTRA_AUDIO_SESSION,
                                                    player.audioSessionId
                                                )
                                                putExtra(
                                                    AudioEffect.EXTRA_PACKAGE_NAME,
                                                    context.packageName
                                                )
                                                putExtra(
                                                    AudioEffect.EXTRA_CONTENT_TYPE,
                                                    AudioEffect.CONTENT_TYPE_MUSIC
                                                )
                                            }
                                        )
                                    } catch (e: ActivityNotFoundException) {
                                        Toaster.e( R.string.audio_equalizer_application_unavailable_message )
                                    }
                                },
                                modifier = Modifier.size( 20.dp )
                            )
                        })
                    }
                }
                ToolbarAction.AUDIO_VIDEO.id -> {
                    if (!placedAtTop && bottomAudioVideo != null) {
                        playerActions.add(PlayerActionSlot(
                            buttonId,
                            nativeHeight = PlayerBottomActionCellHeight,
                            spansTwoCells = true,
                            content = bottomAudioVideo,
                        ))
                    }
                }
                "arrow" -> {
                    val showButtonPlayerArrow by rememberPreference( showButtonPlayerArrowKey, true )
                    if (placedAtTop || showButtonPlayerArrow)
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                icon = R.drawable.chevron_up,
                                contentDescription = stringResource(R.string.player_mini_button_queue),
                                color = colorPalette().accent,
                                enabled = true,
                                onClick = {
                                    showQueue = true
                                },
                                modifier = Modifier.size(24.dp),
                            )
                        })
                }
                "start_radio" -> {
                    val showButtonPlayerStartRadio by rememberPreference( showButtonPlayerStartRadioKey, false )
                    val isRadioActive = binder?.isRadioActive == true
                    val canStartRadio = !offlineMode && !mediaItem.isLocal
                    if ((placedAtTop || showButtonPlayerStartRadio) && (isRadioActive || canStartRadio))
                        playerActions.add(PlayerActionSlot(buttonId) {
                            PlayerActionIcon(
                                // Issue #866 (gh-866): state icon — radio_stop while the radio is
                                // active (the state change is the press feedback).
                                icon = radioButtonIcon(),
                                contentDescription = stringResource(if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start),
                                color = if (isRadioActive) colorPalette().accent else Color.Gray,
                                // Guest lock: Radio is a stateful ON/OFF control owned by the
                                // host — blocked in NZikRadio.startRadio + grayed here
                                enabled = !ltGuestLocked && binder != null,
                                onClick = {
                                    binder?.toggleExplicitRadio { mediaItem.takeIf { canStartRadio } }
                                },
                                modifier = Modifier
                                    .size( 24.dp )
                                    .alpha(guestLockAlpha)
                            )
                        })
                }
                "menu" -> {
                    if (!placedAtTop && showBottomMenu) {
                        val isInLandscape = isLandscape
                        playerActions.add(PlayerActionSlot(buttonId) {
                            val menuLabel = stringResource(R.string.common_action_show_more)
                            PlayerActionIcon(
                                icon = R.drawable.ellipsis_vertical,
                                contentDescription = menuLabel,
                                color = colorPalette().accent,
                                onClick = {
                                    menuState.display {
                                        PlayerMenu(
                                            navController = navController,
                                            onDismiss = menuState::hide,
                                            mediaItem = mediaItem,
                                            binder = binder ?: return@display,
                                            onClosePlayer = onDismiss,
                                            onShowSleepTimer = { showSleepTimerState.value = true },
                                            disableScrollingText = disableScrollingText,
                                            statsMenuControl = statsMenuControl,
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .size(24.dp)
                                    .graphicsLayer {
                                        rotationZ = if (isInLandscape) 90f else 0f
                                    }
                            )
                        })
                    }
                }
            }
        }
    }
    return playerActions
}

internal val defaultPlayerActionBarOrder = listOf(
    "discover", "shuffle", "smart_shuffle", "start_radio", "loop",
    "download", "add_to_playlist", "expanded_player", "lyrics", "visualizer",
    "sleep_timer", "equalizer", "audioVideo", "arrow", "menu",
)

internal fun resolvePlayerActionBarOrder(serialized: String): List<String> =
    (runCatching { Json.parseToJsonElement(serialized).jsonArray.map { it.jsonPrimitive.content } }
        .getOrNull().orEmpty().filter { it in defaultPlayerActionBarOrder } + defaultPlayerActionBarOrder).distinct()

internal const val playerActionBarBottomAudioVideoKey = "playerActionBarBottomAudioVideo"
internal const val playerActionBarTopSlotsKey = "playerActionBarTopSlots"
internal const val emptyPlayerActionBarTopSlot = "none"
internal val defaultPlayerActionBarTopSlots = listOf("collapsePlayer", "audioVideo", "menu")

internal fun resolvePlayerActionBarTopSlots(serialized: String): List<String> {
    val slots = runCatching { Json.parseToJsonElement(serialized).jsonArray }.getOrNull()
        ?: return defaultPlayerActionBarTopSlots
    if (slots.size != defaultPlayerActionBarTopSlots.size) return defaultPlayerActionBarTopSlots
    val supported = (defaultPlayerActionBarTopSlots + defaultPlayerActionBarOrder).toSet()
    val assigned = mutableSetOf<String>()
    return slots.map { slot ->
        val id = (slot as? JsonPrimitive)?.takeIf { it.isString }?.content
        id?.takeIf { it in supported && assigned.add(it) } ?: emptyPlayerActionBarTopSlot
    }
}

internal fun readPlayerActionBarTopSlots(prefs: SharedPreferences): List<String> {
    val stored = prefs.getString(playerActionBarTopSlotsKey, "").orEmpty()
    if (stored.isNotBlank()) return resolvePlayerActionBarTopSlots(stored)
    val surface = ToolbarSurface.PLAYER_TOP
    return resolveLegacyPlayerActionBarTopSlots(
        order = prefs.getString(surface.orderKey, "").orEmpty(),
        showTopBar = prefs.getBoolean(showTopActionsBarKey, true),
        showAudioVideo = prefs.getBoolean(surface.visibilityKey(ToolbarAction.AUDIO_VIDEO), true),
        showBottomMenu = prefs.getBoolean(showButtonPlayerMenuKey, false),
    )
}

/** Converts the legacy spaced row into three fixed positions without moving its visible icons. */
internal fun resolveLegacyPlayerActionBarTopSlots(
    order: String,
    showTopBar: Boolean,
    showAudioVideo: Boolean,
    showBottomMenu: Boolean,
): List<String> {
    if (!showTopBar) return List(defaultPlayerActionBarTopSlots.size) { emptyPlayerActionBarTopSlot }
    val legacy = ToolbarSurface.PLAYER_TOP.resolveOrder(order)
        .filter { showAudioVideo || it != ToolbarAction.AUDIO_VIDEO }
        .map(ToolbarAction::id)
    val slots = if (legacy.size == 2) listOf(legacy.first(), emptyPlayerActionBarTopSlot, legacy.last())
        else legacy
    return if (showBottomMenu) {
        slots.map { if (it == ToolbarAction.MENU.id) emptyPlayerActionBarTopSlot else it }
    } else slots
}
