// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.library.albums.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.toAlbumCreditArtists
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.ordered
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.design.collection.CollectionButtonToolbar
import app.n_zik.android.design.collection.CollectionPageStatus
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.design.state.persist.PersistMapCleanup
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.design.state.persist.persistList
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.database.queries.storeAlbumSourceTracks
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.integration.musicbrainz.MBMetadataHelper
import app.n_zik.android.models.Album
import app.n_zik.android.design.items.SongItemPlaceholders
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.catalogue.AlbumPage
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.feature.library.albums.screen.details.AlbumDetails

@Composable
internal fun OnlineAlbumToolbar(
    bookmark: @Composable () -> Unit,
    actions: Map<ToolbarControl, Button>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    radioActive: Boolean = false,
) {
    val offlineMode by OfflineMode.rememberEnabled()
    val availableActions = if (offlineMode && !radioActive) actions - ToolbarControl.RADIO else actions
    CollectionButtonToolbar(
        bookmark = bookmark,
        buttons = ToolbarSurface.ALBUM_ONLINE.ordered(availableActions),
        modifier = modifier,
        enabled = enabled,
    )
}

@Composable
internal fun AlbumSongsPageStatus(loadedSongsCount: Int, loading: Boolean, loadFailed: Boolean, onRetry: () -> Unit) {
    CollectionPageStatus {
        if (loading) {
            Column(Modifier.align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                SongItemPlaceholders(count = 4, showThumbnail = false)
                if (loadedSongsCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    BasicText(
                        text = pluralStringResource(R.plurals.album_loading_song_count, loadedSongsCount, loadedSongsCount),
                        style = typography().xxs.copy(color = colorPalette().textDisabled),
                    )
                }
            }
        } else {
            val isOnline by NetworkQualityHelper.isNetworkAvailableComposable(LocalContext.current)
            val offlineMode by OfflineMode.rememberEnabled()
            val message = when {
                !loadFailed -> R.string.common_empty_items
                offlineMode || !isOnline -> R.string.common_load_failed_no_connection
                else -> R.string.common_load_failed
            }
            CollectionRetryStatus(
                message = stringResource(message),
                onRetry = onRetry.takeIf { loadFailed },
            )
        }
    }
}

internal fun albumTrackLoadFailed(
    loading: Boolean,
    result: Result<AlbumPage>?,
    cachedCompleteAt: Long?,
): Boolean = !loading && cachedCompleteAt == null && result != null &&
    result.getOrNull()?.songsComplete != true

@OptIn(UnstableApi::class, ExperimentalAnimationApi::class, ExperimentalFoundationApi::class)
@ExperimentalTextApi
@Composable
fun AlbumScreen(
    navController: NavController,
    browseId: String,
    modifier: Modifier = Modifier,
    miniPlayer: @Composable () -> Unit = {}
) {
    PersistMapCleanup(tagPrefix = "album/$browseId/")

    val saveableStateHolder = rememberSaveableStateHolder()

    val transitionEffect by rememberPreference(transitionEffectKey, TransitionEffect.Fade)
    val playerPosition by rememberPreference(playerPositionKey, PlayerPosition.Bottom)

    val preview = LocalThemePreview.current
    var storedAlbum by persist<Album?>("album/$browseId")
    val album = if (preview != null) ThemePreviewDemo.albums.firstOrNull { it.id == browseId } else storedAlbum
    var mbSyncing by remember { mutableStateOf(false) }
    var mbPausedSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) {
        if (preview != null) return@LaunchedEffect
        Database.albumTable
            .findById(browseId)
            .flowOn(NzikDispatchers.DATA)
            .distinctUntilChanged()
            .collect { storedAlbum = it }
    }

    var alternatives by persistList<Innertube.AlbumItem>("album/$browseId/alternatives")
    var description by rememberSaveable { mutableStateOf("") }
    var albumArtistId by rememberSaveable(browseId) { mutableStateOf<String?>(null) }
    val browseGeneration by Innertube.browseSessionGeneration.collectAsStateWithLifecycle()
    var loadedSongsCount by remember(browseId, browseGeneration) { mutableIntStateOf(0) }
    var songLoadResult by remember(browseId, preview, browseGeneration) { mutableStateOf<Result<AlbumPage>?>(null) }
    var retryTracks by remember(browseId, browseGeneration) { mutableIntStateOf(0) }
    var tracksLoading by remember(browseId, preview, browseGeneration) { mutableStateOf(preview == null) }
    LaunchedEffect(browseId, preview, browseGeneration, retryTracks) {
        if (preview != null) return@LaunchedEffect
        val cleanedBrowseId = browseId.removePrefix(MODIFIED_PREFIX)
        val app = appContext()
        val initialGeneration = browseGeneration
        val profile = getActiveProfile(app)
        val ownsBrowse = { getActiveProfile(app) == profile && Innertube.browseSessionGeneration.value == initialGeneration }
        val owner = withContext(NzikDispatchers.DATA) { ProfileWorkOwner.capture(app) }
        val previous = songLoadResult?.getOrNull()?.takeIf { it.trackCheckpoint != null }
        val progress: (Int) -> Unit = { count -> launch(NzikDispatchers.UI) { loadedSongsCount = count } }

        songLoadResult = withContext(NzikDispatchers.DATA) {
            if (previous != null) YtMusic.resumeAlbumTracks(previous, progress, ownsBrowse)
            else YtMusic.getAlbum(cleanedBrowseId, onProgress = progress, canContinue = ownsBrowse)
        }
            .mapCatching { online ->
                val onlineAlbum = online.album
                val authorsText = onlineAlbum.authors.artistEntryNames().joinToString(", ").takeIf(String::isNotBlank)
                val canonicalArtistId = onlineAlbum.authors.toAlbumCreditArtists().singleOrNull()?.id

                Database.awaitWriteBatch {
                    transaction {
                        if (owner == null || !ownsBrowse() || !ProfileWorkOwner.isBound(app, owner)) return@transaction
                        val now = System.currentTimeMillis()
                        val current = albumTable.findByIdDirect(browseId)
                        val inserted = albumTable.insertMetadata(
                            id = browseId,
                            title = onlineAlbum.title,
                            thumbnailUrl = onlineAlbum.thumbnail?.url,
                            year = onlineAlbum.year,
                            authorsText = authorsText,
                            shareUrl = online.url,
                            timestamp = now,
                            isYoutubeAlbum = false,
                            position = -1,
                            lastFetch = now.takeIf { online.songsComplete }
                        )
                        if (inserted == -1L) {
                            albumTable.updateMetadata(
                                id = browseId,
                                title = PropUtils.retainIfModified(current?.title, onlineAlbum.title),
                                thumbnailUrl = PropUtils.retainIfModified(current?.thumbnailUrl, onlineAlbum.thumbnail?.url),
                                year = onlineAlbum.year ?: current?.year,
                                authorsText = PropUtils.retainIfModified(current?.authorsText, authorsText ?: current?.authorsText),
                                shareUrl = online.url,
                                isYoutubeAlbum = current?.isYoutubeAlbum == true,
                                position = current?.position ?: -1,
                                lastFetch = if (online.songsComplete) now else current?.lastFetch
                            )
                        }

                        if (online.songsComplete || current?.lastFetch == null) {
                            storeAlbumSourceTracks(browseId, online)
                        }

                        // Store the YouTube description so the Insights page can reuse it
                        // as a bio fallback without refetching the album page.
                        val ytDescription = online.description?.takeIf { it.isNotBlank() }
                        if (ytDescription != null) {
                            albumTable.findByIdDirect(browseId)?.let { current ->
                                if (current.description != ytDescription) {
                                    albumTable.updateReplace(current.copy(description = ytDescription))
                                }
                            }
                        }
                    }
                }

                if (!ownsBrowse()) throw CancellationException("Album browse access changed")
                albumArtistId = canonicalArtistId
                alternatives = online.otherVersions
                description = online.description ?: ""
                online
            }
            .onFailure { error ->
                if (error is CancellationException) throw error
                Timber.tag("AlbumScreen").w(error, "Unable to load album tracks")
            }
        tracksLoading = false
    }

    LaunchedEffect(album?.id) {
        if (preview != null) return@LaunchedEffect
        val albumEntity = album ?: return@LaunchedEffect
        mbSyncing = true
        try {
            withContext(NzikDispatchers.DATA) {
                val albumId = browseId.removePrefix(MODIFIED_PREFIX)
                Database.transaction {
                    val current = albumTable.findByIdDirect(albumEntity.id)
                    if (current != null && current.youtubeAlbumId != albumId) {
                        albumTable.updateReplace(current.copy(youtubeAlbumId = albumId))
                    }
                }
                MBMetadataHelper.Default.onAlbumViewed(albumEntity.id)
            }
        } finally {
            mbSyncing = false
            mbPausedSeconds = MBMetadataHelper.Default.circuitOpenRemainingSeconds()
        }
    }

    val thumbnailPainter = ImageCacheFactory.Painter(album?.thumbnailUrl)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorPalette().background0)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            val topPadding = 0.dp

            AnimatedContent(
                targetState = 0,
                transitionSpec = {
                    when (transitionEffect) {
                        TransitionEffect.None ->
                            EnterTransition.None togetherWith ExitTransition.None

                        TransitionEffect.Expand ->
                            expandIn(
                                animationSpec = tween(
                                    350,
                                    easing = LinearOutSlowInEasing
                                ),
                                expandFrom = Alignment.BottomStart
                            ).togetherWith(
                                shrinkOut(
                                    animationSpec = tween(
                                        350,
                                        easing = FastOutSlowInEasing
                                    ),
                                    shrinkTowards = Alignment.CenterStart
                                )
                            )

                        TransitionEffect.Fade ->
                            fadeIn(
                                animationSpec = tween(350)
                            ).togetherWith(
                                fadeOut(
                                    animationSpec = tween(350)
                                )
                            )

                        TransitionEffect.Scale ->
                            scaleIn(
                                animationSpec = tween(350)
                            ).togetherWith(
                                scaleOut(
                                    animationSpec = tween(350)
                                )
                            )

                        TransitionEffect.SlideHorizontal,
                        TransitionEffect.SlideVertical -> {
                            val slideDirection = if (targetState > initialState) {
                                if (transitionEffect == TransitionEffect.SlideHorizontal)
                                    AnimatedContentTransitionScope.SlideDirection.Left
                                else
                                    AnimatedContentTransitionScope.SlideDirection.Up
                            } else {
                                if (transitionEffect == TransitionEffect.SlideHorizontal)
                                    AnimatedContentTransitionScope.SlideDirection.Right
                                else
                                    AnimatedContentTransitionScope.SlideDirection.Down
                            }

                            val animationSpec = spring(
                                dampingRatio = 0.9f,
                                stiffness = Spring.StiffnessLow,
                                visibilityThreshold = IntOffset.VisibilityThreshold
                            )

                            slideIntoContainer(slideDirection, animationSpec) togetherWith
                                    slideOutOfContainer(slideDirection, animationSpec)
                        }
                    }
                },
                label = "album",
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(top = topPadding)
            ) { currentTabIndex ->
                saveableStateHolder.SaveableStateProvider(key = currentTabIndex) {
                    AlbumDetails(
                        navController = navController,
                        browseId = browseId,
                        album = album,
                        thumbnailPainter = thumbnailPainter,
                        alternatives = alternatives,
                        description = description,
                        loadedSongsCount = loadedSongsCount,
                        albumArtistId = albumArtistId,
                        songsLoading = tracksLoading,
                        songsLoadFailed = albumTrackLoadFailed(tracksLoading, songLoadResult, album?.lastFetch),
                        onRetrySongs = {
                            tracksLoading = true
                            retryTracks++
                        },
                        expectsTracks = songLoadResult?.getOrNull()?.let { page ->
                            page.songs.isNotEmpty() && (page.songsComplete || album?.lastFetch == null)
                        } == true,
                        mbSyncing = mbSyncing,
                        onMbSyncingChange = { mbSyncing = it },
                        mbPausedSeconds = mbPausedSeconds,
                        onMbPausedSecondsChange = { mbPausedSeconds = it },
                        onSearchClick = {
                            navController.navigate(NavRoutes.search.name)
                        },
                        onSettingsClick = {
                            navController.navigate(NavRoutes.settings.name)
                        }
                    )
                }
            }
        }

        Box(
            modifier = modifier
                .padding(vertical = 5.dp)
                .align(if (playerPosition == PlayerPosition.Top) Alignment.TopCenter else Alignment.BottomCenter)
        ) {
            miniPlayer.invoke()
        }
    }
}
