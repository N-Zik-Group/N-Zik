package app.n_zik.android.feature.mood.screen

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.design.collection.CollectionPageStatus
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.feature.home.screen.grid.MoodGridItemColored
import app.n_zik.android.feature.home.screen.grid.rememberSortedMoods
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.data.models.library.toUiMood
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.center
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.styling.secondary
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.moodCatalogue

@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun MoodsPage(
    navController: NavController
) {

    val generation = Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA).value
    var discoverPage by key(generation) {
        persist<Result<Innertube.DiscoverPage>>("moods/discovery/pageResult/$generation")
    }
    LaunchedEffect(generation) {
        val result = withContext(NzikDispatchers.DATA) { Innertube.moodCatalogue() }
        if (generation != Innertube.browseSessionGeneration.value) return@LaunchedEffect
        discoverPage = retainLastDiscoveryResult(discoverPage, result)
    }
    val moods = rememberSortedMoods(discoverPage?.getOrNull()?.moods.orEmpty())
    val thumbnailSizeDp = Dimensions.thumbnails.album + 24.dp

    val moodAngGenresLazyGridState = rememberLazyGridState()



    Box(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
    ) {
        val showShimmer = forceLoadingShimmerPreview() || discoverPage == null
        val rowFade = rememberShimmerRows(showShimmer, 0)
        val rowModifier = rowFade.modifier(0)
        val failed = !showShimmer && discoverPage?.isFailure == true
        LazyVerticalGrid(
            contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
            state = moodAngGenresLazyGridState,
            columns = GridCells.Adaptive(thumbnailSizeDp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (failed) return@LazyVerticalGrid
            item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                HeaderWithIcon(
                    title = stringResource(R.string.recommendations_moods_and_genres_title),
                    iconId = R.drawable.search,
                    enabled = true,
                    showIcon = false,
                    modifier = Modifier,
                    onClick = {},
                )
            }
            if (showShimmer && moods.isEmpty()) {
                items(8, key = { "mood_loading_$it" }) {
                    LazyShimmer(rowFade) {
                        MoodGridItemColored(null, onClick = {}, thumbnailSizeDp = thumbnailSizeDp, shimmer = true)
                    }
                }
            } else {
                items(moods, key = { if (showShimmer) "preview:${it.endpoint.params ?: it.title}" else it.endpoint.params ?: it.title }) { mood ->
                    if (showShimmer) {
                        LazyShimmer(rowFade) {
                            MoodGridItemColored(mood, onClick = {}, thumbnailSizeDp = thumbnailSizeDp, shimmer = true)
                        }
                        return@items
                    }
                    MoodGridItemColored(
                        mood = mood,
                        onClick = {
                            if (mood.endpoint.browseId != null) {
                                navController.currentBackStackEntry?.savedStateHandle?.set("mood", mood.toUiMood())
                                navController.navigate(NavRoutes.mood.name)
                            }
                        },
                        thumbnailSizeDp = thumbnailSizeDp,
                        modifier = Modifier.animateItem(fadeInSpec = null).then(rowModifier),
                    )
                }
            }
        }
        if (failed) CollectionPageStatus {
            BasicText(
                text = stringResource(R.string.recommendations_load_failed_message),
                style = typography().s.secondary.center,
                modifier = rowModifier.padding(16.dp),
            )
        }
    }
}

internal fun <T> retainLastDiscoveryResult(current: Result<T>?, incoming: Result<T>): Result<T> =
    if (incoming.isFailure && current?.isSuccess == true) current else incoming
