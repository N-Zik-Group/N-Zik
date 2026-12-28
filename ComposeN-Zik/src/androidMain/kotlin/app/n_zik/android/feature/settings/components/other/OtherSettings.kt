package app.n_zik.android.feature.settings.components.other

import app.n_zik.android.feature.settings.components.common.navigation.scrollToSettingsCard
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlot
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.navigation.settingsTopContentPadding
import app.n_zik.android.feature.settings.components.common.registry.visibleCardTitleRes
import app.n_zik.android.feature.settings.components.common.search.filterSettingsSearchHistory
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContent
import app.n_zik.android.feature.settings.components.common.search.settingsSearchDescription
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTitle

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.settings.components.common.search.matchesSetting

private val ModuleLabels = intArrayOf(
    R.string.modules_title,
    R.string.modules_ffmpeg,
    R.string.modules_ffmpeg_description,
)

private val MaintenanceLabels = intArrayOf(
    R.string.maintenance_title,
    R.string.maintenance_open,
    R.string.maintenance_debug_logging_title,
    R.string.settings_logging_error_file_description,
    R.string.logs_action_export,
    R.string.logs_export_debug_description,
)

internal fun otherSettingsFocus(focus: String): String? = when {
    focus == "debug" || focus == "maintenance" -> "maintenance"
    focus == "extensions" || focus == "rescue" -> focus
    else -> null
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun OtherSettings(
    focus: String = ""
) {
    val search = Search(initialVisible = true)
    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())

    val context = LocalContext.current

    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(SearchHistoryStore.PAGE_SETTINGS_OTHER, isHistoryPaused)
    val historyMatches = filterSettingsSearchHistory(history.value, search.inputValue)
    val historyVisible = search.isFocused && historyMatches.isNotEmpty()

    fun recordSearchQuery(query: String = search.inputValue) {
        history.value = SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_OTHER, query)
    }

    val scrollState = rememberScrollState()
    var containerTopY by remember { mutableFloatStateOf(Float.NaN) }
    var maintenanceCardTopY by remember { mutableFloatStateOf(Float.NaN) }
    var extensionsCardTopY by remember { mutableFloatStateOf(Float.NaN) }
    var rescueCardTopY by remember { mutableFloatStateOf(Float.NaN) }

    LaunchedEffect(focus) {
        val target = otherSettingsFocus(focus) ?: return@LaunchedEffect
        scrollState.scrollToSettingsCard({ containerTopY }) {
            when (target) {
                "rescue" -> rescueCardTopY
                "extensions" -> extensionsCardTopY
                else -> maintenanceCardTopY
            }
        }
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

        settingsSearchTitle(searchFocus, R.string.settings_miscellaneous_title, R.drawable.equalizer)

        settingsSearchDescription(searchFocus) {
            SettingsDescription(
                text = stringResource(R.string.settings_miscellaneous_page_description),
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
                history.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_SETTINGS_OTHER, it)
            },
            onQueryDeleteAll = {
                history.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_SETTINGS_OTHER)
            }
        )

        val hasSearchResults = search.inputValue.isBlank() || visibleCardTitleRes(context, 7, search.inputValue).isNotEmpty()
        LaunchedEffect(hasSearchResults) {
            if (!hasSearchResults) scrollState.scrollTo(0)
        }
        OtherSettingsContent(
            search = search,
            onCardPosition = { id, top ->
                when (id) {
                    "maintenance" -> maintenanceCardTopY = top
                    "extensions" -> extensionsCardTopY = top
                    "rescue" -> rescueCardTopY = top
                }
            },
            cardsContainer = { cards -> settingsSearchContent(searchFocus, hasResults = hasSearchResults, query = search.inputValue) { cards() } },
        )



    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun OtherSettingsContent(
    search: Search,
    selectedCards: Set<Int>? = null,
    cardModifier: @Composable (Int) -> Modifier = { Modifier },
    onCardPosition: (String, Float) -> Unit = { _, _ -> },
    cardsContainer: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    cardsContainer {
        SettingsCardSlot(R.string.settings_section_service_lifetime_title, selectedCards, cardModifier) {
            OtherServiceLifetimeCard(search)
        }
        SettingsCardSlot(R.string.settings_section_proxy_title, selectedCards, cardModifier) {
            OtherProxyCard(search)
        }
        SettingsCardSlot(R.string.parental_control, selectedCards, cardModifier) {
            OtherParentalControlCard(search)
        }
        val matchesModules = search.matchesSetting(ModuleLabels)
        AnimatedVisibility(
            visible = (selectedCards == null || R.string.modules_title in selectedCards) && matchesModules,
            enter = settingsCardEnter,
            exit = settingsCardExit
        ) {
            SettingsCardSlot(R.string.modules_title, modifier = { cardModifier(R.string.modules_title).onGloballyPositioned { onCardPosition("extensions", it.positionInRoot().y) } }) {
                ExtensionsSettingsCard()
            }
        }

        val matchesMaintenance = search.matchesSetting(MaintenanceLabels)
        AnimatedVisibility(
            visible = (selectedCards == null || R.string.maintenance_title in selectedCards) && matchesMaintenance,
            enter = settingsCardEnter,
            exit = settingsCardExit
        ) {
            SettingsCardSlot(R.string.maintenance_title, modifier = { cardModifier(R.string.maintenance_title).onGloballyPositioned { onCardPosition("maintenance", it.positionInRoot().y) } }) {
                MaintenanceSettingsCard()
            }
        }

        val matchesRecovery = search.matchesSetting(R.string.recovery_center, R.string.recovery_center_description)
        AnimatedVisibility(
            visible = (selectedCards == null || R.string.recovery_center in selectedCards) && matchesRecovery,
            enter = settingsCardEnter,
            exit = settingsCardExit
        ) {
            SettingsCardSlot(R.string.recovery_center, modifier = { cardModifier(R.string.recovery_center).onGloballyPositioned { onCardPosition("rescue", it.positionInRoot().y) } }) {
                RescueCenterSettingsCard()
            }
        }

        SettingsCardSlot(R.string.settings_reset, selectedCards, cardModifier) {
            OtherResetCard(search)
        }
    }
}
