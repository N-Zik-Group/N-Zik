@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.components.ui.screens.home.feed

import android.annotation.SuppressLint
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
import app.n_zik.android.components.glass.actions.GlassFloatingActions
import app.n_zik.android.components.glass.actions.glassFloatingActionContent
import app.n_zik.android.components.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.components.navigation.rail.LocalSideRailContentInsets
import app.n_zik.android.components.navigation.header.TopOverlayContentPadding
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview
import app.n_zik.android.components.ui.loading.rememberShimmerAlpha
import app.n_zik.android.components.ui.screens.home.activity.homeActivityShelves
import app.n_zik.android.components.ui.screens.home.activity.homeShelfCoverSize
import app.n_zik.android.components.ui.screens.home.feed.sections.ChartsSection
import app.n_zik.android.components.ui.screens.home.feed.sections.MoodsAndGenresSection
import app.n_zik.android.components.ui.screens.home.feed.sections.MoodsSection
import app.n_zik.android.components.ui.screens.home.feed.sections.homeItemInset
import app.n_zik.android.components.ui.screens.home.feed.sections.homeStatusItems
import app.n_zik.android.components.ui.screens.home.feed.sections.moodCardInset
import app.n_zik.android.components.ui.screens.home.feed.sections.myTopQuickPicksItem
import app.n_zik.android.components.ui.screens.home.feed.sections.rememberHomeSectionOrder
import app.n_zik.android.components.ui.screens.home.feed.sections.rememberQuickPicksFollowedArtists
import app.n_zik.android.components.ui.screens.home.feed.sections.rememberQuickPicksRewindPlaylists
import app.n_zik.android.components.ui.screens.home.feed.sections.rememberQuickPicksTopSongs
import app.n_zik.android.components.ui.screens.home.feed.sections.rewindQuickPicksItem
import app.n_zik.android.components.ui.screens.home.feed.state.HomeFeedOnlineEffects
import app.n_zik.android.components.ui.screens.home.feed.state.HomeFeedState
import app.n_zik.android.components.ui.screens.home.loading.ProgressiveShelfHost
import app.n_zik.android.components.ui.screens.home.loading.ShelfSlots
import app.n_zik.android.components.ui.screens.home.loading.shelfResponseArrived
import app.n_zik.android.components.ui.screens.home.online.GenericYtmSections
import app.n_zik.android.components.ui.screens.home.online.GenericYtmShelfPlaceholder
import app.n_zik.android.components.ui.screens.home.online.HomeYtmShelves
import app.n_zik.android.components.ui.screens.home.online.NewAlbumsOfYourArtistsSection
import app.n_zik.android.components.ui.screens.home.online.NewAlbumsSection
import app.n_zik.android.components.ui.screens.home.online.RelatedAlbumsSection
import app.n_zik.android.components.ui.screens.home.online.SimilarArtistsSection
import app.n_zik.android.components.ui.screens.home.online.availableShelves
import app.n_zik.android.components.ui.screens.home.online.genericShelves
import app.n_zik.android.components.ui.screens.home.online.genericYtmSectionItems
import app.n_zik.android.components.ui.screens.home.online.homeShelvesPending
import app.n_zik.android.components.ui.screens.home.quickpicks.recommendations.QuickPicksGrid
import app.n_zik.android.components.ui.screens.home.quickpicks.recommendations.quickPicksTipsItems
import app.n_zik.android.components.ui.screens.home.quickpicks.recommendations.visibleQuickPicksSlots
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.components.navigation.floating.MultiFloatingActionsContainer
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.px
import app.n_zik.android.core.settings.DataStoreUtils
import app.n_zik.android.utils.media.PlaybackSurface
import app.n_zik.android.utils.WelcomeMessage
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.media.asSong
import app.n_zik.android.core.settings.disableScrollingTextKey
import app.n_zik.android.utils.forcePlay
import app.n_zik.android.utils.media.fromSurface
import app.n_zik.android.utils.configuration.isLandscape
import app.n_zik.android.core.settings.rememberDataStoreBooleanPreference
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.showAlbumsForYouKey
import app.n_zik.android.core.settings.showAllHitsKey
import app.n_zik.android.core.settings.showChartsKey
import app.n_zik.android.core.settings.showCoverAndRemixesKey
import app.n_zik.android.core.settings.showFeaturedPlaylistsKey
import app.n_zik.android.core.settings.showFloatingIconKey
import app.n_zik.android.core.settings.showForgottenFavoritesKey
import app.n_zik.android.core.settings.showFreshFindsOldFavoritesKey
import app.n_zik.android.core.settings.showFreshNewMusicKey
import app.n_zik.android.core.settings.showFromTheCommunityKey
import app.n_zik.android.core.settings.showGenericYtmSectionsKey
import app.n_zik.android.core.settings.showLivePerformancesKey
import app.n_zik.android.core.settings.showMixedForYouKey
import app.n_zik.android.core.settings.showMonthlyPlaylistsKey
import app.n_zik.android.core.settings.showMoodsAndGenresKey
import app.n_zik.android.core.settings.showMoodsKey
import app.n_zik.android.core.settings.showMusicVideosForYouKey
import app.n_zik.android.core.settings.showMyTopPlaylistKey
import app.n_zik.android.core.settings.showNewAlbumsArtistsKey
import app.n_zik.android.core.settings.showNewAlbumsKey
import app.n_zik.android.core.settings.showNewReleasesKey
import app.n_zik.android.core.settings.showPlaylistMightLikeKey
import app.n_zik.android.core.settings.showRelatedAlbumsKey
import app.n_zik.android.core.settings.showSimilarArtistsKey
import app.n_zik.android.core.settings.showTipsKey
import app.n_zik.android.core.settings.showTodaysBiggestHitsKey
import app.n_zik.android.core.settings.showTopMusicVideosKey
import app.n_zik.android.core.settings.showTrendingCommunityPlaylistsKey
import app.n_zik.android.core.settings.showTrendingInShortsKey
import app.n_zik.android.core.settings.showTrendingSongsForYouKey
import app.n_zik.android.core.settings.showYourDailyDiscoverKey
import app.n_zik.innertube.Innertube

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@ExperimentalTextApi
@SuppressLint("SuspiciousIndentation")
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
    val homePending = preview == null && isOnline && home.homeShelvesPending(
        refreshing = state.refreshing.value,
        hasResult = state.homePageResult.value != null,
    )
    val chartsPending = preview == null && isOnline && state.chartsPageInit.value == null &&
        state.chartsPageResult.value == null
    val discoverPending = preview == null && isOnline && state.discoverPageInit.value == null &&
        state.discoverPageResult.value == null
    val relatedPending = preview == null && isOnline && state.relatedPageResult.value == null

    val railPadding = LocalSideRailContentInsets.current.asPaddingValues()
    val endPaddingValues = windowInsets.only(WindowInsetsSides.End)
        .add(LocalSideRailContentInsets.current.only(WindowInsetsSides.Start)).asPaddingValues()
    val moodInset = homeItemInset - moodCardInset
    val gridsContentPadding = PaddingValues(
        start = moodInset + endPaddingValues.calculateStartPadding(LocalLayoutDirection.current),
        end = moodInset + endPaddingValues.calculateEndPadding(LocalLayoutDirection.current),
    )
    val sectionTextModifier = Modifier.padding(horizontal = 12.dp).padding(top = 16.dp, bottom = 8.dp).padding(endPaddingValues)
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    ProgressiveShelfHost(
        reveals = state.shelfMemory.forRevision(state.manualRefreshRevision.value),
        loading = shelfResponseArrived(home),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val itemInHorizontalGridWidth = maxWidth * (if (isLandscape && maxWidth * 0.475f >= 320.dp) 0.375f else 0.7f)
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
            val albumThumbnailSizeDp = homeShelfCoverSize
            val albumThumbnailSizePx = albumThumbnailSizeDp.px
            val artistThumbnailSizeDp = 92.dp
            val artistThumbnailSizePx = artistThumbnailSizeDp.px
            val playlistThumbnailSizeDp = 108.dp
            val playlistThumbnailSizePx = playlistThumbnailSizeDp.px
            val songThumbnailSizeDp = Dimensions.thumbnails.song
            val songThumbnailSizePx = songThumbnailSizeDp.px

            val showTips by rememberPreference(showTipsKey, true)
            val displayedSectionTitles = remember(manualRevision) { mutableSetOf<String>() }
            val availableHome = remember(home) { home?.availableShelves() }
            val activityShelves = homeActivityShelves(
                availableHome, isOnline, parentalControlEnabled, railPadding, navController, disableScrollingText, manualRevision, state.shelfMemory,
                trendingIds = remember(history, playEventType) {
                    if (playEventType == PlayEventsType.CasualPlayed) emptySet()
                    else history.mapTo(mutableSetOf()) { it.id }
                },
            )
            val genericHome = remember(availableHome) { availableHome?.genericShelves() }

            val genericPending = homePending || forceShimmer && genericHome?.sections.isNullOrEmpty()
            val genericOpacity = rememberShimmerAlpha(genericPending || forceShimmer)
            val retainGenericSlots by remember(genericOpacity) {
                derivedStateOf { genericOpacity.value > 0f }
            }

            val artistsResult = rememberQuickPicksFollowedArtists(preview, manualRevision)
            val artists = artistsResult.orEmpty()

            val newReleaseAlbumsFiltered = remember(state.discoverPageInit.value, artists) {
                state.discoverPageInit.value?.newReleaseAlbums?.filter { album ->
                    artists.any { it.name == album.authors?.firstOrNull()?.name }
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
                albumThumbnailSizePx = albumThumbnailSizePx,
                albumThumbnailSizeDp = albumThumbnailSizeDp,
                songThumbnailSizePx = songThumbnailSizePx,
                songThumbnailSizeDp = songThumbnailSizeDp,
                playlistThumbnailSizePx = playlistThumbnailSizePx,
                playlistThumbnailSizeDp = playlistThumbnailSizeDp,
                disableScrollingText = { disableScrollingText },
                endPaddingValues = endPaddingValues,
                navController = navController,
                onAlbumClick = onAlbumClick,
                onArtistClick = onArtistClick,
                onPlaylistClick = onPlaylistClick,
                displayedSectionTitles = displayedSectionTitles,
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

                sectionOrder.filter { isOnline || it in localSectionIds }.forEach { sectionId ->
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
                                    albumThumbnailSizePx, albumThumbnailSizeDp, songThumbnailSizePx, songThumbnailSizeDp,
                                    playlistThumbnailSizePx, playlistThumbnailSizeDp, disableScrollingText, endPaddingValues,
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
                        }
                        "charts" -> {
                            item(key = "charts") {
                                if (showCharts) {
                                    ShelfSlots(forceShimmer || chartsPending, empty = state.chartsPageInit.value == null) { slots ->
                                        ChartsSection(showCharts, state.chartsPageInit.value, selectedCountryCode, onSelectedCountryCodeChange, navController, onPlaylistClick, onArtistClick, endPaddingValues, playlistThumbnailSizePx, playlistThumbnailSizeDp, songThumbnailSizePx, songThumbnailSizeDp, disableScrollingText, parentalControlEnabled, displayedSectionTitles, itemInHorizontalGridWidth, forcePlaceholder = slots)
                                    }
                                }
                            }
                        }
                        "related_albums" -> {
                            val hasRelatedAlbums = state.relatedPageResult.value?.getOrNull()?.albums?.isNotEmpty() == true
                            item(key = "related_albums") {
                                if (showRelatedAlbums) {
                                    ShelfSlots(forceShimmer || relatedPending, empty = !hasRelatedAlbums) { slots ->
                                        RelatedAlbumsSection(state.relatedPageResult.value?.getOrNull(), showRelatedAlbums, onAlbumClick, navController, albumThumbnailSizePx, albumThumbnailSizeDp, disableScrollingText, endPaddingValues, sectionTextModifier, displayedSectionTitles, forcePlaceholder = slots)
                                    }
                                }
                            }
                        }
                        "similar_artists" -> {
                            val hasSimilarArtists = state.relatedPageResult.value?.getOrNull()?.artists?.isNotEmpty() == true
                            item(key = "similar_artists") {
                                if (showSimilarArtists) {
                                    ShelfSlots(forceShimmer || relatedPending, empty = !hasSimilarArtists) { slots ->
                                        SimilarArtistsSection(state.relatedPageResult.value?.getOrNull(), showSimilarArtists, onArtistClick, navController, artistThumbnailSizePx, artistThumbnailSizeDp, disableScrollingText, endPaddingValues, sectionTextModifier, displayedSectionTitles, forcePlaceholder = slots)
                                    }
                                }
                            }
                        }
                        "new_albums_artists" -> {
                            val hasNewAlbumsArtists = newReleaseAlbumsFiltered.isNotEmpty()
                            val newAlbumsArtistsPending = artistsResult == null ||
                                (artists.isNotEmpty() && discoverPending)
                            item(key = "new_albums_artists") {
                                if (showNewAlbumsArtists) {
                                    ShelfSlots(forceShimmer || newAlbumsArtistsPending, empty = !hasNewAlbumsArtists) { slots ->
                                        NewAlbumsOfYourArtistsSection(state.discoverPageInit.value, artists, newReleaseAlbumsFiltered, showNewAlbumsArtists, onAlbumClick, navController, albumThumbnailSizePx, albumThumbnailSizeDp, disableScrollingText, endPaddingValues, sectionTextModifier, showTitle = true, forcePlaceholder = slots)
                                    }
                                }
                            }
                        }
                        "new_albums" -> {
                            val hasNewAlbums = state.discoverPageInit.value?.newReleaseAlbums?.isNotEmpty() == true
                            item(key = "new_albums") {
                                if (showNewAlbums) {
                                    ShelfSlots(forceShimmer || discoverPending, empty = !hasNewAlbums) { slots ->
                                        NewAlbumsSection(state.discoverPageInit.value, showNewAlbums, onAlbumClick, navController, albumThumbnailSizePx, albumThumbnailSizeDp, disableScrollingText, endPaddingValues, displayedSectionTitles, showTitle = true, forcePlaceholder = slots)
                                    }
                                }
                            }
                        }
                        "moods_genres" -> {
                            item(key = "moods_genres") {
                                if (showMoodsAndGenres) {
                                    MoodsAndGenresSection(showMoodsAndGenres, state.discoverPageInit.value, onMoodClick, navController, gridsContentPadding, displayedSectionTitles, forcePlaceholder = forceShimmer || discoverPending)
                                }
                            }
                        }
                        "my_top" -> myTopQuickPicksItem(
                            showMyTop = { showMyTop },
                            myTopSongs = myTopSongs,
                            myTopPending = isOnline && myTopSongsResult == null,
                            forceShimmer = forceShimmer,
                            navController = navController,
                            endPaddingValues = endPaddingValues,
                            sectionTextModifier = sectionTextModifier,
                            itemInHorizontalGridWidth = itemInHorizontalGridWidth,
                        )
                        "rewind" -> rewindQuickPicksItem(
                            showRewind = showRewind,
                            rewindPlaylists = rewindPlaylists,
                            rewindPending = isOnline && rewindResult == null,
                            forceShimmer = forceShimmer,
                            navController = navController,
                            endPaddingValues = endPaddingValues,
                            sectionTextModifier = sectionTextModifier,
                            playlistThumbnailSizePx = playlistThumbnailSizePx,
                            playlistThumbnailSizeDp = playlistThumbnailSizeDp,
                            disableScrollingText = { disableScrollingText },
                        )
                        "moods" -> {
                            val hasMoods = !home?.chips.isNullOrEmpty()
                            item(key = "moods", contentType = "moods") {
                                if (showMoods) {
                                    MoodsSection(
                                        home, onChipClick, gridsContentPadding, displayedSectionTitles,
                                        pendingItems = homePending, forcePlaceholder = forceShimmer || (homePending && !hasMoods),
                                    )
                                }
                            }
                        }
                        else -> ytmShelves.addItem(this, sectionId)
                    }
                }

                homeStatusItems(isOnline, state, currentYouTubeLoggedIn, refresh, onSettingsClick)
            }

            GlassFloatingActions(floatingBackdrop) {
                val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
                if (showFloatingIcon)
                    Box(modifier = Modifier.fillMaxSize()) {
                        MultiFloatingActionsContainer(iconId = R.drawable.search, onClick = onSearchClick, onClickSettings = onSettingsClick, onClickSearch = onSearchClick)
                    }
            }
        }
    }
}

private val localSectionIds = setOf("quick_access", "tips", "history", "my_top", "rewind")
