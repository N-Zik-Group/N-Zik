package app.n_zik.android.feature.settings.components.ai

import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlot
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.navigation.settingsTopContentPadding
import app.n_zik.android.feature.settings.components.common.registry.visibleCardTitleRes
import app.n_zik.android.feature.settings.components.common.search.filterSettingsSearchHistory
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContent
import app.n_zik.android.feature.settings.components.common.search.settingsSearchDescription
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTitle

import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.HomeSectionsSettingsDialog
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference

/** Coordinates AI cards, history and existing deep links. */
@UnstableApi
@Composable
fun AIRecommendationSettings(
    navController: NavController,
    ytLoggedIn: Boolean = false,
    focus: String = ""
) {
    val context = LocalContext.current
    val search = Search(initialVisible = true)
    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())

    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(SearchHistoryStore.PAGE_SETTINGS_AI, isHistoryPaused)
    val historyMatches = filterSettingsSearchHistory(history.value, search.inputValue)
    val historyVisible = search.isFocused && historyMatches.isNotEmpty()

    fun recordSearchQuery(query: String = search.inputValue) {
        history.value = SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_AI, query)
    }


    val scrollState = rememberScrollState()
    var containerTopY by remember { mutableFloatStateOf(-1f) }
    var rewindCardTopY by remember { mutableFloatStateOf(-1f) }
    var statisticsCardTopY by remember { mutableFloatStateOf(-1f) }

    LaunchedEffect(focus) {
        if (focus != "rewind" && focus != "statistics") return@LaunchedEffect


        val focusedRewind = focus == "rewind"
        val offset = snapshotFlow {
            val cardTopY = if (focusedRewind) rewindCardTopY else statisticsCardTopY
            if (cardTopY < 0f || containerTopY < 0f) -1f
            else cardTopY - containerTopY + scrollState.value
        }.first { it >= 0f }
        scrollState.animateScrollTo(offset.roundToInt())
    }

    Column(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .onGloballyPositioned { containerTopY = it.positionInRoot().y }
            .settingsTopContentPadding()
    ) {


        settingsSearchTitle(searchFocus, if (!ytLoggedIn) R.string.settings_recommendations_title else R.string.home_title, if (!ytLoggedIn) R.drawable.sparkles else R.drawable.ytmusic)

        settingsSearchDescription(searchFocus) {
            SettingsDescription(
                text = stringResource(R.string.home_feed_description),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }

        search.SearchBar(this, barPadding = searchFocus.barPadding, onSearch = { recordSearchQuery() })

        SearchHistorySection(
            visible = historyVisible,
            queries = historyMatches,
            allQueries = history.value,
            onQueryClick = { search.input = TextFieldValue(it); recordSearchQuery(it); search.isFocused = false },
            onQueryDelete = {
                history.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_SETTINGS_AI, it)
            },
            onQueryDeleteAll = {
                history.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_SETTINGS_AI)
            }
        )

        val hasSearchResults = search.inputValue.isBlank() || visibleCardTitleRes(context, 3, search.inputValue).isNotEmpty()
        LaunchedEffect(hasSearchResults) {
            if (!hasSearchResults) scrollState.scrollTo(0)
        }
        AIRecommendationSettingsContent(
            search = search,
            navController = navController,
            onCardPosition = { id, top ->
                when (id) {
                    "rewind" -> rewindCardTopY = top
                    "statistics" -> statisticsCardTopY = top
                }
            },
            cardsContainer = { cards -> settingsSearchContent(searchFocus, hasResults = hasSearchResults, query = search.inputValue) { cards() } },
        )



    }
}

@UnstableApi
@Composable
internal fun AIRecommendationSettingsContent(
    search: Search,
    navController: NavController,
    selectedCards: Set<Int>? = null,
    cardModifier: @Composable (Int) -> Modifier = { Modifier },
    onCardPosition: (String, Float) -> Unit = { _, _ -> },
    cardsContainer: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    HomeSectionsSettingsDialog.Render()
    val quickPicksEnabled by rememberPreference(enableQuickPicksPageKey, true)
    val context = LocalContext.current
    val showRewind = if (selectedCards != null) {
        R.string.rewind_settings_title in selectedCards
    } else {
        R.string.rewind_settings_title in visibleCardTitleRes(context, 3, search.inputValue)
    }
    cardsContainer {
        if (selectedCards == null || R.string.settings_section_home_visibility_title in selectedCards) {
            SettingsCardSlot(R.string.settings_section_home_visibility_title, order = 0, modifier = { cardModifier(R.string.settings_section_home_visibility_title) }) {
                AiGeneralCard(search)
            }
        }
        if (quickPicksEnabled && (selectedCards == null || R.string.home_feed_title in selectedCards)) {
            SettingsCardSlot(R.string.home_feed_title, order = 1, modifier = { cardModifier(R.string.home_feed_title) }) {
                AiHomeCard(search)
            }
        }
        if (showRewind) {
            SettingsCardSlot(R.string.rewind_settings_title, order = 2, modifier = { cardModifier(R.string.rewind_settings_title).onGloballyPositioned { onCardPosition("rewind", it.positionInRoot().y) } }) {
                RewindSettingsCard(
                    onOpenRewind = { navController.navigate(NavRoutes.rewindHome.name) },
                )
            }
        }
        if (selectedCards == null || R.string.settings_section_smart_recommendations_title in selectedCards) {
            SettingsCardSlot(R.string.settings_section_smart_recommendations_title, order = 3, modifier = { cardModifier(R.string.settings_section_smart_recommendations_title) }) {
                AiRecommendationsCard(search)
            }
        }
        if (selectedCards == null || R.string.settings_section_quick_picks_refresh_title in selectedCards) {
            SettingsCardSlot(R.string.settings_section_quick_picks_refresh_title, order = 4, modifier = { cardModifier(R.string.settings_section_quick_picks_refresh_title) }) {
                AiDataCard(search)
            }
        }
        if (selectedCards == null || R.string.statistics_title in selectedCards) {
            SettingsCardSlot(R.string.statistics_title, order = 5, modifier = { cardModifier(R.string.statistics_title).onGloballyPositioned { onCardPosition("statistics", it.positionInRoot().y) } }) {
                AiStatisticsCard(search, navController)
            }
        }
        if (selectedCards == null || R.string.playlist_top in selectedCards) {
            SettingsCardSlot(R.string.playlist_top, order = 6, modifier = { cardModifier(R.string.playlist_top) }) {
                AiTopPlaylistsCard(search)
            }
        }
        if (selectedCards == null || R.string.settings_reset in selectedCards) {
            SettingsCardSlot(R.string.settings_reset, order = 7, modifier = { cardModifier(R.string.settings_reset) }) {
                AiResetCard(search)
            }
        }
    }
}
