package app.n_zik.android.feature.home.screen.feed.content

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.floating.MultiFloatingActionsContainer
import app.n_zik.android.app.navigation.header.TopOverlayContentPadding
import app.n_zik.android.app.navigation.rail.LocalSideRailContentInsets
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.recommendations.visibleQuickPicksSlots
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberDataStoreBooleanPreference
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showAlbumsForYouKey
import app.n_zik.android.data.settings.showAllHitsKey
import app.n_zik.android.data.settings.showChartsKey
import app.n_zik.android.data.settings.showCoverAndRemixesKey
import app.n_zik.android.data.settings.showFeaturedPlaylistsKey
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.data.settings.showForgottenFavoritesKey
import app.n_zik.android.data.settings.showFreshFindsOldFavoritesKey
import app.n_zik.android.data.settings.showFreshNewMusicKey
import app.n_zik.android.data.settings.showFromTheCommunityKey
import app.n_zik.android.data.settings.showGenericYtmSectionsKey
import app.n_zik.android.data.settings.showLivePerformancesKey
import app.n_zik.android.data.settings.showMixedForYouKey
import app.n_zik.android.data.settings.showMonthlyPlaylistsKey
import app.n_zik.android.data.settings.showMoodsAndGenresKey
import app.n_zik.android.data.settings.showMoodsKey
import app.n_zik.android.data.settings.showMusicVideosForYouKey
import app.n_zik.android.data.settings.showMyTopPlaylistKey
import app.n_zik.android.data.settings.showNewAlbumsArtistsKey
import app.n_zik.android.data.settings.showNewAlbumsKey
import app.n_zik.android.data.settings.showNewReleasesKey
import app.n_zik.android.data.settings.showPlaylistMightLikeKey
import app.n_zik.android.data.settings.showRelatedAlbumsKey
import app.n_zik.android.data.settings.showSimilarArtistsKey
import app.n_zik.android.data.settings.showTipsKey
import app.n_zik.android.data.settings.showTodaysBiggestHitsKey
import app.n_zik.android.data.settings.showTopMusicVideosKey
import app.n_zik.android.data.settings.showTrendingCommunityPlaylistsKey
import app.n_zik.android.data.settings.showTrendingInShortsKey
import app.n_zik.android.data.settings.showTrendingSongsForYouKey
import app.n_zik.android.data.settings.showYourDailyDiscoverKey
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerAlpha
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.toast.WelcomeMessage
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.feature.home.screen.activity.homeActivityShelves
import app.n_zik.android.feature.home.screen.activity.homeShelfCoverSize
import app.n_zik.android.feature.home.screen.feed.sections.ChartsSection
import app.n_zik.android.feature.home.screen.feed.sections.MoodsAndGenresSection
import app.n_zik.android.feature.home.screen.feed.sections.MoodsSection
import app.n_zik.android.feature.home.screen.feed.sections.homeItemInset
import app.n_zik.android.feature.home.screen.feed.sections.homeStatusItems
import app.n_zik.android.feature.home.screen.feed.sections.moodCardInset
import app.n_zik.android.feature.home.screen.feed.sections.myTopQuickPicksItem
import app.n_zik.android.feature.home.screen.feed.sections.rememberHomeSectionOrder
import app.n_zik.android.feature.home.screen.feed.sections.rememberQuickPicksFollowedArtists
import app.n_zik.android.feature.home.screen.feed.sections.rememberQuickPicksRewindPlaylists
import app.n_zik.android.feature.home.screen.feed.sections.rememberQuickPicksTopSongs
import app.n_zik.android.feature.home.screen.feed.sections.rewindQuickPicksItem
import app.n_zik.android.feature.home.screen.feed.state.HomeFeedOnlineEffects
import app.n_zik.android.feature.home.screen.feed.state.HomeFeedState
import app.n_zik.android.feature.home.screen.loading.ProgressiveShelfHost
import app.n_zik.android.feature.home.screen.loading.ShelfSlots
import app.n_zik.android.feature.home.screen.loading.shelfResponseArrived
import app.n_zik.android.feature.home.screen.online.GenericYtmSections
import app.n_zik.android.feature.home.screen.online.GenericYtmShelfPlaceholder
import app.n_zik.android.feature.home.screen.online.HomeYtmShelves
import app.n_zik.android.feature.home.screen.online.NewAlbumsOfYourArtistsSection
import app.n_zik.android.feature.home.screen.online.NewAlbumsSection
import app.n_zik.android.feature.home.screen.online.RelatedAlbumsSection
import app.n_zik.android.feature.home.screen.online.SimilarArtistsSection
import app.n_zik.android.feature.home.screen.online.availableShelves
import app.n_zik.android.feature.home.screen.online.genericShelves
import app.n_zik.android.feature.home.screen.online.genericYtmSectionItems
import app.n_zik.android.feature.home.screen.online.homeShelvesPending
import app.n_zik.android.feature.home.screen.quickpicks.recommendations.QuickPicksGrid
import app.n_zik.android.feature.home.screen.quickpicks.recommendations.quickPicksTipsItems
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@ExperimentalTextApi
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@ExperimentalComposeUiApi
@UnstableApi
internal @Composable
fun HomeFeedContent(
    state: HomeFeedState,
    scrollState: LazyListState,
    isOnline: Boolean,
    refresh: () -> Unit,
    navController: NavController,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onSearchClick: () -> Unit,
    onMoodClick: (mood: Innertube.Mood.Item) -> Unit,
    onChipClick: (chip: Innertube.Chip) -> Unit,
    onSettingsClick: () -> Unit,
    onPlayEventTypeChange: (PlayEventsType) -> Unit,
    onSelectedCountryCodeChange: (Countries) -> Unit,
    currentYouTubeLoggedIn: Boolean,
    playEventType: PlayEventsType,
    selectedCountryCode: Countries,
    parentalControlEnabled: Boolean,
    windowInsets: WindowInsets,
    topContentInsetProvider: () -> Dp = { 0.dp },
) {
    val preview = LocalThemePreview.current
    val binder = LocalPlayerServiceBinder.current
    val scope = rememberCoroutineScope()
    var isQuickPicksLoading by remember { mutableStateOf(false) }
    val forceShimmer = forceLoadingShimmerPreview()

    val home = state.homePageInit.value
    HomeFeedOnlineEffects(state, isOnline, isPreview = preview != null, refresh = refresh)
    val pending = state.pendingShelves(home, preview, isOnline)
    val homePending = pending.home

    val railPadding = LocalSideRailContentInsets.current.asPaddingValues()
    val endPaddingValues = windowInsets.only(WindowInsetsSides.End)
        .add(LocalSideRailContentInsets.current.only(WindowInsetsSides.Start)).asPaddingValues()
    val moodInset = homeItemInset - moodCardInset
    val gridsContentPadding = PaddingValues(
        start = moodInset + endPaddingValues.calculateStartPadding(LocalLayoutDirection.current),
        end = moodInset + endPaddingValues.calculateEndPadding(LocalLayoutDirection.current),
    )
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    ProgressiveShelfHost(
        reveals = state.shelfMemory.forRevision(state.manualRefreshRevision.value),
        loading = shelfResponseArrived(home),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val itemInHorizontalGridWidth = quickPicksGridWidth(maxWidth)
            val gridDirection = LocalLayoutDirection.current
            val viewportWidth = maxWidth - endPaddingValues.calculateStartPadding(gridDirection) -
                endPaddingValues.calculateEndPadding(gridDirection)
            val initialSlots = visibleQuickPicksSlots(viewportWidth.value, itemInHorizontalGridWidth.value)
            val manualRevision = state.manualRefreshRevision.value
            val history = state.trendingList.value
            val related = state.relatedPageResult.value
            val personalized = state.ytmQuickPicks.value
            val historyPending = !state.loadedQuickPicks.value
            val onlinePending = state.onlineRecommendationsPending(isOnline, currentYouTubeLoggedIn)
            RecommendationSlots(
                state, history, related, personalized, historyPending, onlinePending, manualRevision, initialSlots, isOnline, preview,
            )
            val albumThumbnailSizeDp = homeShelfCoverSize
            val artistThumbnailSizeDp = 92.dp
            val playlistThumbnailSizeDp = 108.dp
            val songThumbnailSizeDp = Dimensions.thumbnails.song

            val showTips by rememberPreference(showTipsKey, true)
            val displayedSectionTitles = remember(manualRevision) { mutableSetOf<String>() }
            val availableHome = remember(home) { home?.availableShelves() }
            val activityShelves = homeActivityShelves(
                availableHome, isOnline, parentalControlEnabled, railPadding, navController, disableScrollingText, manualRevision, state.shelfMemory,
                trendingIds = rememberTrendingSongIds(history, playEventType),
            )
            val genericHome = remember(availableHome) { availableHome?.genericShelves() }

            val genericPending = pending.generic(genericHome, forceShimmer)
            val genericOpacity = rememberShimmerAlpha(genericPending || forceShimmer)
            val retainGenericSlots by remember(genericOpacity) { derivedStateOf { genericOpacity.value > 0f } }

            val artistsResult = rememberQuickPicksFollowedArtists(preview, manualRevision)
            val artists = artistsResult.orEmpty()

            val newReleaseAlbumsFiltered = remember(state.discoverPageInit.value, artists) {
                val followedNames = artists.mapTo(hashSetOf<String?>()) { it.name }
                state.discoverPageInit.value?.newReleaseAlbums?.filter { album ->
                    album.authors?.firstOrNull()?.name in followedNames
                }.orEmpty()
            }

            val myTopSongsResult = rememberQuickPicksTopSongs(preview, manualRevision)
            val myTopSongs = myTopSongsResult.orEmpty()

            val showRewindPlaylists by rememberPreference(showMonthlyPlaylistsKey, true)
            val rewindEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_ENABLED, true)
            val rewindMonthlyEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
            val rewindYearlyEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
            val showRewind = rewindEnabled && showRewindPlaylists
            val rewindResult = rememberQuickPicksRewindPlaylists(preview, manualRevision)
            val rewindPlaylists = rewindResult.orEmpty().filter { item ->
                RewindPlaylists.visibleInLibrary(item.playlist.name, rewindEnabled, rewindMonthlyEnabled, rewindYearlyEnabled)
            }

            val sectionOrder = rememberHomeSectionOrder()
            val showCharts by rememberPreference(showChartsKey, true)
            val showRelatedAlbums by rememberPreference(showRelatedAlbumsKey, true)
            val showSimilarArtists by rememberPreference(showSimilarArtistsKey, true)
            val showNewAlbumsArtists by rememberPreference(showNewAlbumsArtistsKey, true)
            val showNewAlbums by rememberPreference(showNewAlbumsKey, true)
            val showPlaylistMightLike by rememberPreference(showPlaylistMightLikeKey, true)
            val showMoodsAndGenres by rememberPreference(showMoodsAndGenresKey, true)
            val showMyTop by rememberPreference(showMyTopPlaylistKey, true)
            val showFreshFindsOldFavorites by rememberPreference(showFreshFindsOldFavoritesKey, true)
            val showMixedForYou by rememberPreference(showMixedForYouKey, true)
            val showForgottenFavorites by rememberPreference(showForgottenFavoritesKey, true)
            val showYourDailyDiscover by rememberPreference(showYourDailyDiscoverKey, true)
            val showFreshNewMusic by rememberPreference(showFreshNewMusicKey, true)
            val showNewReleases by rememberPreference(showNewReleasesKey, true)
            val showAlbumsForYou by rememberPreference(showAlbumsForYouKey, true)
            val showTodaysBiggestHits by rememberPreference(showTodaysBiggestHitsKey, true)
            val showAllHits by rememberPreference(showAllHitsKey, true)
            val showFeaturedPlaylists by rememberPreference(showFeaturedPlaylistsKey, true)
            val showTrendingCommunityPlaylists by rememberPreference(showTrendingCommunityPlaylistsKey, true)
            val showFromTheCommunity by rememberPreference(showFromTheCommunityKey, true)
            val showTrendingSongsForYou by rememberPreference(showTrendingSongsForYouKey, true)
            val showTopMusicVideos by rememberPreference(showTopMusicVideosKey, true)
            val showCoverAndRemixes by rememberPreference(showCoverAndRemixesKey, true)
            val showTrendingInShorts by rememberPreference(showTrendingInShortsKey, true)
            val showMusicVideosForYou by rememberPreference(showMusicVideosForYouKey, true)
            val showLivePerformances by rememberPreference(showLivePerformancesKey, true)
            val showMoods by rememberPreference(showMoodsKey, true)
            val showGenericYtmSections by rememberPreference(showGenericYtmSectionsKey, true)

            val ytmShelves = HomeYtmShelves(
                sections = availableHome?.sections.orEmpty(),
                showShelf = mapOf(
                    "playlists_might_like" to { showPlaylistMightLike },
                    "fresh_finds_old_favorites" to { showFreshFindsOldFavorites },
                    "mixed_for_you" to { showMixedForYou },
                    "forgotten_favorites" to { showForgottenFavorites },
                    "your_daily_discover" to { showYourDailyDiscover },
                    "fresh_new_music" to { showFreshNewMusic },
                    "new_releases" to { showNewReleases },
                    "albums_for_you" to { showAlbumsForYou },
                    "todays_biggest_hits" to { showTodaysBiggestHits },
                    "all_hits" to { showAllHits },
                    "featured_playlists" to { showFeaturedPlaylists },
                    "trending_community_playlists" to { showTrendingCommunityPlaylists },
                    "from_the_community" to { showFromTheCommunity },
                    "trending_songs_for_you" to { showTrendingSongsForYou },
                    "top_music_videos" to { showTopMusicVideos },
                    "cover_and_remixes" to { showCoverAndRemixes },
                    "trending_in_shorts" to { showTrendingInShorts },
                    "music_videos_for_you" to { showMusicVideosForYou },
                    "live_performances" to { showLivePerformances },
                ),
                homePending = homePending,
                forceShimmer = forceShimmer,
                railWidth = itemInHorizontalGridWidth,
                albumThumbnailSizeDp = albumThumbnailSizeDp,
                playlistThumbnailSizeDp = playlistThumbnailSizeDp,
                disableScrollingText = { disableScrollingText },
                endPaddingValues = endPaddingValues,
                navController = navController,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onPlaylistClick = onPlaylistClick,
                displayedSectionTitles = displayedSectionTitles,
            )

            val pageShelves = HomePageShelves(
                state, home, pending, forceShimmer, selectedCountryCode, onSelectedCountryCodeChange,
                navController, onPlaylistClick, onArtistClick, onAlbumClick, onMoodClick, onChipClick,
                endPaddingValues, gridsContentPadding, itemInHorizontalGridWidth, albumThumbnailSizeDp,
                artistThumbnailSizeDp, playlistThumbnailSizeDp, songThumbnailSizeDp, { disableScrollingText },
                parentalControlEnabled, displayedSectionTitles, artistsResult, newReleaseAlbumsFiltered,
                { showCharts }, { showRelatedAlbums }, { showSimilarArtists }, { showNewAlbumsArtists },
                { showNewAlbums }, { showMoodsAndGenres }, { showMoods }, ytmShelves,
            )

            val floatingBackdrop = rememberGlassFloatingActionBackdrop()

            LazyColumn(
                state = scrollState,
                contentPadding = remember(topContentInsetProvider) { TopOverlayContentPadding(topContentInsetProvider) },
                modifier = Modifier
                    .glassFloatingActionContent(floatingBackdrop)
                    .background(colorPalette().background0)
                    .fillMaxHeight()
            ) {
                item(key = "welcome") {
                    Box(Modifier.padding(railPadding)) { WelcomeMessage() }
                }

                visibleSectionIds(sectionOrder, isOnline).forEach { sectionId ->
                    when (sectionId) {
                        "generic_ytm_sections" -> if (showGenericYtmSections) {
                            genericYtmSectionItems(
                                homePage = genericHome,
                                pending = genericPending,
                                pendingOpacity = genericOpacity,
                                retainPending = retainGenericSlots && !forceShimmer,
                                forcePlaceholder = forceShimmer,
                                placeholder = {
                                    GenericYtmShelfPlaceholder(endPaddingValues, albumThumbnailSizeDp, playlistThumbnailSizeDp)
                                },
                            ) { sectionPage ->
                                GenericYtmSections(
                                    sectionPage, displayedSectionTitles, itemInHorizontalGridWidth,
                                    albumThumbnailSizeDp, playlistThumbnailSizeDp, disableScrollingText, endPaddingValues,
                                    navController, onAlbumClick, onArtistClick, onPlaylistClick,
                                    pendingItems = homePending, forcePlaceholder = forceShimmer,
                                )
                            }
                        }
                        "quick_access", "history" -> activityShelves(sectionId)
                        "tips" -> if (showTips) {
                            quickPicksTipsItems(
                                state = state,
                                binder = binder,
                                scope = scope,
                                railPadding = railPadding,
                                playEventType = playEventType,
                                onPlayEventTypeChange = onPlayEventTypeChange,
                                isLoading = { isQuickPicksLoading },
                                setLoading = { isQuickPicksLoading = it },
                            ) {
                                HomeQuickPicksGrid(
                                    state, playEventType, itemInHorizontalGridWidth, navController, endPaddingValues,
                                    preview, historyPending, onlinePending, initialSlots, forceShimmer, binder,
                                )
                            }
                        }
                        "my_top" -> myTopQuickPicksItem(
                            showMyTop = { showMyTop },
                            myTopSongs = myTopSongs,
                            myTopPending = isOnline && myTopSongsResult == null,
                            forceShimmer = forceShimmer,
                            navController = navController,
                            endPaddingValues = endPaddingValues,
                            itemInHorizontalGridWidth = itemInHorizontalGridWidth,
                        )
                        "rewind" -> rewindQuickPicksItem(
                            showRewind = showRewind,
                            rewindPlaylists = rewindPlaylists,
                            rewindPending = isOnline && rewindResult == null,
                            forceShimmer = forceShimmer,
                            navController = navController,
                            endPaddingValues = endPaddingValues,
                            playlistThumbnailSizeDp = playlistThumbnailSizeDp,
                            disableScrollingText = { disableScrollingText },
                        )
                        else -> pageShelves.addItem(this, sectionId)
                    }
                }

                homeStatusItems(isOnline, state, currentYouTubeLoggedIn, refresh, onSettingsClick)
            }

            GlassFloatingActions(floatingBackdrop) { HomeFeedActions(onSearchClick, onSettingsClick) }
        }
    }
}

@Composable
private fun rememberTrendingSongIds(history: List<Song>, playEventType: PlayEventsType): Set<String> =
    remember(history, playEventType) {
        if (playEventType == PlayEventsType.CasualPlayed) emptySet()
        else history.mapTo(mutableSetOf()) { it.id }
    }

private data class PendingShelves(val home: Boolean, val charts: Boolean, val discover: Boolean, val related: Boolean)

@UnstableApi
private fun HomeFeedState.pendingShelves(home: HomePage?, preview: ThemePreviewSession?, isOnline: Boolean): PendingShelves {
    val homePending = preview == null && isOnline && home.homeShelvesPending(
        refreshing = refreshing.value,
        hasResult = homePageResult.value != null,
    )
    val chartsPending = preview == null && isOnline && chartsPageInit.value == null &&
        chartsPageResult.value == null
    val discoverPending = preview == null && isOnline && discoverPageInit.value == null &&
        discoverPageResult.value == null
    val relatedPending = preview == null && isOnline && relatedPageResult.value == null
    return PendingShelves(homePending, chartsPending, discoverPending, relatedPending)
}

@UnstableApi
@Composable
private fun RecommendationSlots(
    state: HomeFeedState,
    history: List<Song>,
    related: Result<Innertube.RelatedPage?>?,
    personalized: List<Song>,
    historyPending: Boolean,
    onlinePending: Boolean,
    manualRevision: Int,
    initialSlots: Int,
    isOnline: Boolean,
    preview: ThemePreviewSession?,
) {
    LaunchedEffect(state, history, related, personalized, historyPending, onlinePending, manualRevision, initialSlots, isOnline) {
        if (preview != null) return@LaunchedEffect
        val initial = state.initialRecommendations(isOnline)
        val suggestions = if (isOnline) {
            personalized + related?.getOrNull()?.songs.orEmpty().map { it.asSong } +
                if (onlinePending || historyPending) initial else emptyList()
        } else emptyList()
        val slots = state.source.slots(
            previous = state.recommendations.value.ifEmpty { initial },
            history = history,
            suggestions = suggestions,
            historyPending = historyPending,
            onlinePending = onlinePending,
            revision = manualRevision,
            initialSlots = initialSlots,
        )
        state.publishRecommendations(manualRevision, slots, isOnline)
    }
}

@Composable
private fun quickPicksGridWidth(maxWidth: Dp) =
    maxWidth * if (isLandscape && maxWidth * 0.475f >= 320.dp) 0.375f else 0.7f

@UnstableApi
@Composable
private fun HomeQuickPicksGrid(
    state: HomeFeedState,
    playEventType: PlayEventsType,
    itemInHorizontalGridWidth: Dp,
    navController: NavController,
    endPaddingValues: PaddingValues,
    preview: ThemePreviewSession?,
    historyPending: Boolean,
    onlinePending: Boolean,
    initialSlots: Int,
    forceShimmer: Boolean,
    binder: PlayerServiceModern.Binder?,
) {
    QuickPicksGrid(
        recommendations = state.recommendations.value,
        trendingList = state.trendingList.value,
        playEventType = playEventType,
        itemInHorizontalGridWidth = itemInHorizontalGridWidth,
        navController = navController,
        endPaddingValues = endPaddingValues,
        isLoading = preview == null && (historyPending || onlinePending),
        initialSlots = initialSlots,
        forcePlaceholder = forceShimmer,
        onSongClick = { song ->
            if (song.isLocal) {
                binder?.stopRadio()
                binder?.player?.forcePlay(song.asMediaItem.fromSurface(PlaybackSurface.QuickPicks))
            } else {
                binder?.startRadio(song.asMediaItem.fromSurface(PlaybackSurface.QuickPicks), true)
            }
        },
        scrollToStartTrigger = state.refreshKey.value
    )
}

@OptIn(ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun HomeFeedActions(onSearchClick: () -> Unit, onSettingsClick: () -> Unit) {
    val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
    if (showFloatingIcon) Box(modifier = Modifier.fillMaxSize()) {
        MultiFloatingActionsContainer(
            iconId = R.drawable.search, onClick = onSearchClick, onClickSettings = onSettingsClick, onClickSearch = onSearchClick,
        )
    }
}

@UnstableApi
private class HomePageShelves(
    private val state: HomeFeedState,
    private val home: HomePage?,
    private val pending: PendingShelves,
    private val forceShimmer: Boolean,
    private val selectedCountryCode: Countries,
    private val onSelectedCountryCodeChange: (Countries) -> Unit,
    private val navController: NavController,
    private val onPlaylistClick: (String) -> Unit,
    private val onArtistClick: (String) -> Unit,
    private val onAlbumClick: (String) -> Unit,
    private val onMoodClick: (Innertube.Mood.Item) -> Unit,
    private val onChipClick: (Innertube.Chip) -> Unit,
    private val endPaddingValues: PaddingValues,
    private val gridsContentPadding: PaddingValues,
    private val itemInHorizontalGridWidth: Dp,
    private val albumThumbnailSizeDp: Dp,
    private val artistThumbnailSizeDp: Dp,
    private val playlistThumbnailSizeDp: Dp,
    private val songThumbnailSizeDp: Dp,
    private val disableScrollingText: () -> Boolean,
    private val parentalControlEnabled: Boolean,
    private val displayedSectionTitles: MutableSet<String>,
    private val artistsResult: List<Artist>?,
    private val newReleaseAlbumsFiltered: List<Innertube.AlbumItem>,
    private val showCharts: () -> Boolean,
    private val showRelatedAlbums: () -> Boolean,
    private val showSimilarArtists: () -> Boolean,
    private val showNewAlbumsArtists: () -> Boolean,
    private val showNewAlbums: () -> Boolean,
    private val showMoodsAndGenres: () -> Boolean,
    private val showMoods: () -> Boolean,
    private val ytmShelves: HomeYtmShelves,
) {
    fun addItem(scope: LazyListScope, sectionId: String) {
        when (sectionId) {
            "charts" -> scope.pageShelf(sectionId, showCharts, pending.charts, { state.chartsPageInit.value == null }) { slots ->
                ChartsSection(showCharts(), state.chartsPageInit.value, selectedCountryCode, onSelectedCountryCodeChange, navController, onPlaylistClick, onArtistClick, endPaddingValues, playlistThumbnailSizeDp, songThumbnailSizeDp, disableScrollingText(), parentalControlEnabled, displayedSectionTitles, itemInHorizontalGridWidth, forcePlaceholder = slots)
            }
            "related_albums" -> {
                val hasRelatedAlbums = state.relatedPageResult.value?.getOrNull()?.albums?.isNotEmpty() == true
                scope.pageShelf(sectionId, showRelatedAlbums, pending.related, { !hasRelatedAlbums }) { slots ->
                    RelatedAlbumsSection(state.relatedPageResult.value?.getOrNull(), showRelatedAlbums(), onAlbumClick, navController, albumThumbnailSizeDp, disableScrollingText(), endPaddingValues, displayedSectionTitles, forcePlaceholder = slots)
                }
            }
            "similar_artists" -> {
                val hasSimilarArtists = state.relatedPageResult.value?.getOrNull()?.artists?.isNotEmpty() == true
                scope.pageShelf(sectionId, showSimilarArtists, pending.related, { !hasSimilarArtists }) { slots ->
                    SimilarArtistsSection(state.relatedPageResult.value?.getOrNull(), showSimilarArtists(), onArtistClick, navController, artistThumbnailSizeDp, disableScrollingText(), endPaddingValues, displayedSectionTitles, forcePlaceholder = slots)
                }
            }
            "new_albums_artists" -> {
                val artists = artistsResult.orEmpty()
                val hasNewAlbumsArtists = newReleaseAlbumsFiltered.isNotEmpty()
                val newAlbumsArtistsPending = artistsResult == null ||
                    (artists.isNotEmpty() && pending.discover)
                scope.pageShelf(sectionId, showNewAlbumsArtists, newAlbumsArtistsPending, { !hasNewAlbumsArtists }) { slots ->
                    NewAlbumsOfYourArtistsSection(state.discoverPageInit.value, artists, newReleaseAlbumsFiltered, showNewAlbumsArtists(), onAlbumClick, navController, albumThumbnailSizeDp, disableScrollingText(), endPaddingValues, showTitle = true, forcePlaceholder = slots)
                }
            }
            "new_albums" -> {
                val hasNewAlbums = state.discoverPageInit.value?.newReleaseAlbums?.isNotEmpty() == true
                scope.pageShelf(sectionId, showNewAlbums, pending.discover, { !hasNewAlbums }) { slots ->
                    NewAlbumsSection(state.discoverPageInit.value, showNewAlbums(), onAlbumClick, navController, albumThumbnailSizeDp, disableScrollingText(), endPaddingValues, displayedSectionTitles, showTitle = true, forcePlaceholder = slots)
                }
            }
            "moods_genres" -> moodsAndGenres(scope)
            "moods" -> moods(scope)
            else -> ytmShelves.addItem(scope, sectionId)
        }
    }

    private fun moodsAndGenres(scope: LazyListScope) {
        scope.item(key = "moods_genres") {
            if (showMoodsAndGenres()) {
                MoodsAndGenresSection(showMoodsAndGenres(), state.discoverPageInit.value, onMoodClick, navController, gridsContentPadding, displayedSectionTitles, forcePlaceholder = forceShimmer || pending.discover)
            }
        }
    }

    private fun moods(scope: LazyListScope) {
        val hasMoods = !home?.chips.isNullOrEmpty()
        scope.item(key = "moods", contentType = "moods") {
            if (showMoods()) {
                MoodsSection(
                    home, onChipClick, gridsContentPadding, displayedSectionTitles,
                    pendingItems = pending.home, forcePlaceholder = forceShimmer || (pending.home && !hasMoods),
                )
            }
        }
    }

    private fun LazyListScope.pageShelf(
        key: String,
        show: () -> Boolean,
        loading: Boolean,
        empty: () -> Boolean,
        content: @Composable (Boolean) -> Unit,
    ) {
        item(key = key) {
            if (show()) ShelfSlots(forceShimmer || loading, empty(), content = content)
        }
    }
}

private fun visibleSectionIds(order: List<String>, online: Boolean) =
    order.filter { online || it in localSectionIds }

private fun PendingShelves.generic(homePage: HomePage?, forced: Boolean) =
    home || forced && homePage?.sections.isNullOrEmpty()

private val localSectionIds = setOf("quick_access", "tips", "history", "my_top", "rewind")
