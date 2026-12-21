package app.n_zik.android.feature.settings.components.ui

import app.n_zik.android.feature.settings.dialog.navigation.DockToolbarSettingsDialog
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlot
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.navigation.InterfaceSettingsShortcuts
import app.n_zik.android.feature.settings.components.common.navigation.settingsTopContentPadding
import app.n_zik.android.feature.settings.components.common.registry.SettingsGlassItem
import app.n_zik.android.feature.settings.components.common.registry.SettingsThemeStoreItem
import app.n_zik.android.feature.settings.components.common.registry.visibleCardTitleRes
import app.n_zik.android.feature.settings.components.common.search.filterSettingsSearchHistory
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContent
import app.n_zik.android.feature.settings.components.common.search.settingsSearchDescription
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTitle

import kotlin.math.roundToInt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.collection.HistorySortSettingsDialog
import app.n_zik.android.feature.settings.dialog.collection.LocalPlaylistSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.collection.LocalPlaylistToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeLibrarySortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeLibraryToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomePlaylistsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSectionsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeTabsSettingsDialog
import app.n_zik.android.feature.settings.dialog.toolbar.interfaceToolbarSettingsDialogs
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference

/** Interface settings orchestration; cards own their preferences and actions. */
@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
fun UiSettings(
    navController: NavController,
    focus: String = "",
    onOpenGlass: () -> Unit = { navController.navigate("${NavRoutes.settings.name}?tab=1&focus=glass") },
) {
    val search = Search(initialVisible = true)
    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())
    val context = LocalContext.current
    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(SearchHistoryStore.PAGE_SETTINGS_UI, isHistoryPaused)
    val historyMatches = filterSettingsSearchHistory(history.value, search.inputValue)
    val historyVisible = search.isFocused && historyMatches.isNotEmpty()

    fun recordSearchQuery(query: String = search.inputValue) {
        history.value = SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_UI, query)
    }

    // Scroll to the Burger menu card when the screen was opened with focus=burger
    // (spec-customizable-burger-menu: long press on the Settings burger item).
    val scrollState = rememberScrollState()
    var containerTopY by remember { mutableFloatStateOf(-1f) }
    var burgerCardTopY by remember { mutableFloatStateOf(-1f) }

    LaunchedEffect(focus) {
        if (focus != "burger") return@LaunchedEffect
        // The card may be off-screen but is still laid out: wait until its position is
        // measured (read inside snapshotFlow, see the same mechanism in OtherSettings).
        val offset = snapshotFlow {
            if (burgerCardTopY < 0f || containerTopY < 0f) -1f
            else burgerCardTopY - containerTopY + scrollState.value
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

        settingsSearchTitle(searchFocus, R.string.settings_interface_title, R.drawable.ic_launcher_monochrome)

        settingsSearchDescription(searchFocus) {
            SettingsDescription(
                text = stringResource(R.string.settings_interface_page_description),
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
                history.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_SETTINGS_UI, it)
            },
            onQueryDeleteAll = {
                history.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_SETTINGS_UI)
            }
        )

        val hasSearchResults = search.inputValue.isBlank() || visibleCardTitleRes(context, 1, search.inputValue).isNotEmpty()
        if (search.inputValue.isBlank()) {
            InterfaceSettingsShortcuts { item ->
                when (item) {
                    SettingsGlassItem -> onOpenGlass()
                    SettingsThemeStoreItem -> navController.navigate(NavRoutes.themeStore.name)
                    else -> Unit
                }
            }
        }
        LaunchedEffect(hasSearchResults) {
            if (!hasSearchResults) scrollState.scrollTo(0)
        }
        UiSettingsContent(
            search = search,
            navController = navController,
            onCardPosition = { _, top -> burgerCardTopY = top },
            cardsContainer = { cards -> settingsSearchContent(searchFocus, hasResults = hasSearchResults, query = search.inputValue, content = cards) },
        )
    }
}

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Suppress("UNUSED_PARAMETER")
@Composable
internal fun UiSettingsContent(
    search: Search,
    navController: NavController,
    selectedCards: Set<Int>? = null,
    cardModifier: @Composable (Int) -> Modifier = { Modifier },
    onCardPosition: (String, Float) -> Unit = { _, _ -> },
    cardsContainer: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    DockToolbarSettingsDialog.Render()
    HomeTabsSettingsDialog.Render()
    HomePlaylistsSettingsDialog.Render()
    HomeSongsSettingsDialog.Render()
    HomeArtistsSettingsDialog.Render()
    HomeAlbumsSettingsDialog.Render()
    HomeSectionsSettingsDialog.Render()
    HomeSongsToolbarSettingsDialog.Render()
    HomeArtistsToolbarSettingsDialog.Render()
    HomeAlbumsToolbarSettingsDialog.Render()
    HomeLibraryToolbarSettingsDialog.Render()
    interfaceToolbarSettingsDialogs.forEach { it.Render() }
    HomeSongsSortSettingsDialog.Render()
    HomeAlbumsSortSettingsDialog.Render()
    HomeArtistsSortSettingsDialog.Render()
    HomeLibrarySortSettingsDialog.Render()
    HistorySortSettingsDialog.Render()
    LocalPlaylistSortSettingsDialog.Render()
    LocalPlaylistToolbarSettingsDialog.Render()
    cardsContainer {
        if (selectedCards == null || R.string.settings_interface_title in selectedCards) {
            SettingsCardSlot(R.string.settings_interface_title, modifier = { cardModifier(R.string.settings_interface_title) }) {
                UiInterfaceCard(search)
            }
        }
        if (selectedCards == null || R.string.settings_dock_title in selectedCards) {
            SettingsCardSlot(R.string.settings_dock_title, modifier = { cardModifier(R.string.settings_dock_title) }) {
                UiFloatingDockCard(search)
            }
        }
        if (selectedCards == null || R.string.common_color_source_theme in selectedCards) {
            SettingsCardSlot(R.string.common_color_source_theme, modifier = { cardModifier(R.string.common_color_source_theme) }) {
                UiThemeCard(search)
            }
        }
        if (selectedCards == null || R.string.settings_use_font_type in selectedCards) {
            SettingsCardSlot(R.string.settings_use_font_type, modifier = { cardModifier(R.string.settings_use_font_type) }) {
                UiFontCard(search)
            }
        }
        if (selectedCards == null || R.string.settings_swipe_actions_title in selectedCards) {
            SettingsCardSlot(R.string.settings_swipe_actions_title, modifier = { cardModifier(R.string.settings_swipe_actions_title) }) {
                UiSwipeCard(search)
            }
        }
        if (selectedCards == null || R.string.home_tabs_settings in selectedCards) {
            SettingsCardSlot(R.string.home_tabs_settings, modifier = { cardModifier(R.string.home_tabs_settings) }) {
                UiHomeTabsCard(search)
            }
        }
        if (selectedCards == null || R.string.settings_navigation_menu_title in selectedCards) {
            SettingsCardSlot(R.string.settings_navigation_menu_title, modifier = { cardModifier(R.string.settings_navigation_menu_title) }) {
                val burgerSearchContextMatch = search.inputValue.isBlank() ||
                    stringResource(R.string.settings_navigation_menu_title).contains(search.inputValue, true) ||
                    stringResource(R.string.settings_navigation_menu_customization_description).contains(search.inputValue, true)
                AnimatedVisibility(
                    visible = burgerSearchContextMatch,
                    enter = settingsCardEnter,
                    exit = settingsCardExit,
                ) {
                    BurgerMenuSettingsCard(
                        modifier = Modifier.testTag("ui.card.burger")
                            .onGloballyPositioned { onCardPosition("burger", it.positionInRoot().y) }
                    )
                }
            }
        }
        if (selectedCards == null || R.string.settings_library_toolbar_title in selectedCards) {
            SettingsCardSlot(R.string.settings_library_toolbar_title, modifier = { cardModifier(R.string.settings_library_toolbar_title) }) {
                UiToolbarsCard(search)
            }
        }
        if (selectedCards == null || R.string.library_sort_menu in selectedCards) {
            SettingsCardSlot(R.string.library_sort_menu, modifier = { cardModifier(R.string.library_sort_menu) }) {
                UiSortMenusCard(search)
            }
        }
        if (selectedCards == null || R.string.settings_reset in selectedCards) {
            SettingsCardSlot(R.string.settings_reset, modifier = { cardModifier(R.string.settings_reset) }) {
                UiResetCard(search)
            }
        }
    }
}
