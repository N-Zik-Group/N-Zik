package app.n_zik.android.feature.settings.components.data

import app.n_zik.android.feature.settings.components.common.navigation.settingsTopContentPadding
import app.n_zik.android.feature.settings.components.common.reset.RestartPlayerService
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
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.backup.dialog.ImportBackupDialog
import app.n_zik.android.feature.backup.exporting.dialog.ExportBackupDialog
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.settings.components.common.search.filterSettingsSearchHistory
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlot
import app.n_zik.android.feature.settings.components.common.reset.settingsPlayerRestartRequest
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageDescription
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContent
import app.n_zik.android.feature.settings.components.common.search.settingsSearchDescription
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTitle
import app.n_zik.android.feature.settings.components.common.registry.visibleCardTitleRes
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.settings.components.data.backup.DataBackupCard
import app.n_zik.android.feature.settings.components.data.space.DataStorageCard

/** Coordinates the Data cards, page search and the existing history deep link. */
@UnstableApi
@Composable
fun DataSettings(
    navController: NavController,
    focus: String = ""
) {
    val search = Search(initialVisible = true)
    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())

    val context = LocalContext.current

    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(SearchHistoryStore.PAGE_SETTINGS_DATA, isHistoryPaused)
    val historyMatches = filterSettingsSearchHistory(history.value, search.inputValue)
    val historyVisible = search.isFocused && historyMatches.isNotEmpty()

    fun recordSearchQuery(query: String = search.inputValue) {
        history.value = SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_DATA, query)
    }
    val scrollState = rememberScrollState()
    var viewportTopY by remember { mutableFloatStateOf(Float.NaN) }
    var historyRowContentY by remember { mutableFloatStateOf(Float.NaN) }
    fun historyOffset(): Int? = (historyRowContentY - viewportTopY)
        .takeIf(Float::isFinite)?.roundToInt()?.coerceAtLeast(0)

    LaunchedEffect(focus) {
        if (focus != DataSettingTargets.HISTORY_FOCUS) return@LaunchedEffect
        // Entry reflow can move the card during the scroll; finish against its latest measured position.
        snapshotFlow { historyOffset() }.first { offset ->
            if (offset == null) false else {
                scrollState.animateScrollTo(offset)
                historyOffset() == offset
            }
        }
    }

    Column(
        modifier = Modifier
            .background(colorPalette().background0)
            .fillMaxHeight()
            .fillMaxWidth()
            .onGloballyPositioned { viewportTopY = it.positionInRoot().y }
            .verticalScroll(scrollState)
            .settingsTopContentPadding()
    ) {

        settingsSearchTitle(searchFocus, R.string.settings_data_title, R.drawable.server)

        settingsSearchDescription(searchFocus) {
            SettingsPageDescription(stringResource(R.string.settings_data_page_description))
        }

        search.SearchBar(this, barPadding = searchFocus.barPadding, onSearch = { recordSearchQuery() })

        SearchHistorySection(
            visible = historyVisible,
            queries = historyMatches,
            allQueries = history.value,
            onQueryClick = { search.input = TextFieldValue(it); recordSearchQuery(it); search.isFocused = false },
            onQueryDelete = {
                history.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_SETTINGS_DATA, it)
            },
            onQueryDeleteAll = {
                history.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_SETTINGS_DATA)
            }
        )

        val hasSearchResults = search.inputValue.isBlank() || visibleCardTitleRes(context, 4, search.inputValue).isNotEmpty()
        LaunchedEffect(hasSearchResults) {
            if (!hasSearchResults) scrollState.scrollTo(0)
        }
        DataSettingsContent(
            search, navController,
            historyOpenModifier = if (focus == DataSettingTargets.HISTORY_FOCUS) {
                Modifier.onGloballyPositioned {
                    historyRowContentY = it.positionInRoot().y + scrollState.value
                }
            } else Modifier,
            cardsContainer = { cards -> settingsSearchContent(searchFocus, hasResults = hasSearchResults, query = search.inputValue) { cards() } }
        )


    }
}

@UnstableApi
@Composable
internal fun DataSettingsContent(
    search: Search,
    navController: NavController,
    selectedCards: Set<Int>? = null,
    cardModifier: @Composable (Int) -> Modifier = { Modifier },
    historyOpenModifier: Modifier = Modifier,
    cardsContainer: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    val requestPlayerRestart = settingsPlayerRestartRequest()
    val context = LocalContext.current
    ExportBackupDialog.Render()
    ImportBackupDialog.Render()
    cardsContainer {
        if (R.string.settings_section_backup_and_restore_title in visibleCardTitleRes(context, 4, search.inputValue) &&
            (selectedCards == null || R.string.settings_section_backup_and_restore_title in selectedCards)
        ) {
            SettingsCardSlot(R.string.settings_section_backup_and_restore_title, modifier = { cardModifier(R.string.settings_section_backup_and_restore_title) }) { DataBackupCard(search) }
        }
        if (R.string.storage_breakdown_title in visibleCardTitleRes(context, 4, search.inputValue) &&
            (selectedCards == null || R.string.storage_breakdown_title in selectedCards)
        ) {
            SettingsCardSlot(
                R.string.storage_breakdown_title,
                modifier = { cardModifier(R.string.storage_breakdown_title) },
            ) {
                DataStorageCard(search, requestPlayerRestart)
            }
        }
        if (selectedCards == null || R.string.library_history_title in selectedCards) {
            SettingsCardSlot(R.string.library_history_title, modifier = { cardModifier(R.string.library_history_title) }) {
                DataHistoryCard(search, navController, openModifier = historyOpenModifier)
            }
        }
        if (selectedCards == null || R.string.settings_reset in selectedCards) {
            SettingsCardSlot(R.string.settings_reset, modifier = { cardModifier(R.string.settings_reset) }) { DataResetCard(search) }
        }
        if (selectedCards == null) RestartPlayerService()
    }
}
