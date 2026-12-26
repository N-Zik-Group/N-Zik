package app.n_zik.android.feature.rewind.screen.deck

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

import app.n_zik.android.data.profiles.preferences.FaceAvatar
import app.n_zik.android.feature.rewind.screen.RewindDeckPageCount
import app.n_zik.android.feature.rewind.screen.data.RewindData
import app.n_zik.android.feature.rewind.screen.data.RewindPeriod
import app.n_zik.android.feature.rewind.screen.rewindImageDecorationPolicy
import app.n_zik.android.feature.rewind.screen.slides.LocalRewindActive
import app.n_zik.android.feature.rewind.screen.slides.LocalRewindShaderWarm
import app.n_zik.android.feature.rewind.screen.slides.LocalRewindTextScale
import app.n_zik.android.feature.rewind.screen.slides.RewindAlbumsCard
import app.n_zik.android.feature.rewind.screen.slides.RewindDaysCard
import app.n_zik.android.feature.rewind.screen.slides.RewindDeepCutsCard
import app.n_zik.android.feature.rewind.screen.slides.RewindDiscoveryCard
import app.n_zik.android.feature.rewind.screen.slides.RewindIntroCard
import app.n_zik.android.feature.rewind.screen.slides.RewindListenerBadgeCard
import app.n_zik.android.feature.rewind.screen.slides.RewindListeningDaysCard
import app.n_zik.android.feature.rewind.screen.slides.RewindMonthlyCard
import app.n_zik.android.feature.rewind.screen.slides.RewindPeakTimeCard
import app.n_zik.android.feature.rewind.screen.slides.RewindTopAlbumCard
import app.n_zik.android.feature.rewind.screen.slides.RewindTopArtistSpotlightCard
import app.n_zik.android.feature.rewind.screen.slides.RewindTopArtistsCard
import app.n_zik.android.feature.rewind.screen.slides.RewindTopPlaylistsCard
import app.n_zik.android.feature.rewind.screen.slides.RewindTopSongCard
import app.n_zik.android.feature.rewind.screen.slides.RewindTopSongsCard
import app.n_zik.android.feature.rewind.screen.slides.RewindTotalTimeCard
import app.n_zik.android.feature.rewind.screen.slides.RewindYearsCard
import app.n_zik.android.feature.rewind.screen.slides.finale.RewindFinaleCard
import app.n_zik.android.feature.rewind.screen.slides.rememberRewindScale

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RewindDeckPager(
    pagerState: PagerState,
    scope: CoroutineScope,
    period: RewindPeriod,
    data: RewindData,
    username: String,
    faceAvatar: FaceAvatar?,
    shareMode: Boolean,
    onShareSlide: (() -> Unit)?,
    regeneratePlaylist: (suspend () -> Int)?,
    regenerateAlltime: (suspend () -> Int)?,
    onExportDeck: () -> Unit,
) {
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
        key = { it }
    ) { page ->
        val active = pagerState.currentPage == page && !pagerState.isScrollInProgress
        // Shader is pre-warmed one page early so swiping never "pops" a fresh background
        val shaderWarm = page in (pagerState.currentPage - 1)..(pagerState.currentPage + 1)
        val next: () -> Unit = {
            scope.launch {
                if (page < RewindDeckPageCount - 1) {
                    pagerState.animateScrollToPage(
                        page + 1,
                        animationSpec = tween(480, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
        CompositionLocalProvider(
            rewindImageDecorationPolicy(),
            LocalRewindActive provides active,
            LocalRewindShaderWarm provides shaderWarm,
            LocalRewindTextScale provides rememberRewindScale()
        ) {
            when (page) {
                0 -> RewindIntroCard(data, username, page, RewindDeckPageCount, active, next, onShareSlide, faceAvatar)
                1 -> RewindListenerBadgeCard(data, page, RewindDeckPageCount, active, next, onShareSlide)
                2 -> RewindTotalTimeCard(data, page, RewindDeckPageCount, active, next, onShareSlide)
                3 -> RewindTopSongCard(data.topSongs, data.periodLabel, page, RewindDeckPageCount, active, next, onShareSlide)
                4 -> RewindTopArtistsCard(data.topArtists, data.periodLabel, page, RewindDeckPageCount, active, next, onShareSlide)
                5 -> RewindTopArtistSpotlightCard(data.topArtists.firstOrNull(), data.periodLabel, page, RewindDeckPageCount, active, next, onShareSlide)
                6 -> RewindTopSongsCard(data.topSongs, data.periodLabel, page, RewindDeckPageCount, active, next, onShareSlide)
                7 -> RewindDeepCutsCard(data.topSongs, data.periodLabel, page, RewindDeckPageCount, active, next, onShareSlide)
                8 -> RewindPeakTimeCard(data, page, RewindDeckPageCount, active, next, onShareSlide)
                9 -> RewindListeningDaysCard(data, page, RewindDeckPageCount, active, next, onShareSlide)
                10 -> RewindDiscoveryCard(data, page, RewindDeckPageCount, active, next, onShareSlide)
                11 -> RewindTopAlbumCard(data.topAlbums.firstOrNull(), data.periodLabel, page, RewindDeckPageCount, active, next, onShareSlide)
                12 -> RewindAlbumsCard(data.topAlbums, data.periodLabel, page, RewindDeckPageCount, active, next, onShareSlide)
                13 -> RewindTopPlaylistsCard(data.topPlaylists, data.periodLabel, page, RewindDeckPageCount, active, next, onShareSlide)
                14 -> when (period) {
                    // A single-month deck breaks the month down day by day instead of
                    // showing twelve months of which only one has data
                    is RewindPeriod.Month -> RewindDaysCard(data, page, RewindDeckPageCount, active, next, onShareSlide)
                    // The all-time deck charts one bar per year with data
                    is RewindPeriod.Global -> RewindYearsCard(data, page, RewindDeckPageCount, active, next, onShareSlide)
                    else -> RewindMonthlyCard(data, page, RewindDeckPageCount, active, next, onShareSlide)
                }
                else -> RewindFinaleCard(
                    data = data,
                    username = username,
                    page = page,
                    pageCount = RewindDeckPageCount,
                    active = active,
                    shareMode = shareMode,
                    onShareSlide = onShareSlide,
                    onRegeneratePlaylist = regeneratePlaylist,
                    onRegenerateAlltime = regenerateAlltime,
                    onShare = onExportDeck,
                    onRestart = {
                        scope.launch {
                            pagerState.animateScrollToPage(
                                0,
                                animationSpec = tween(560, easing = FastOutSlowInEasing)
                            )
                        }
                    }
                )
            }
        }
    }
}
