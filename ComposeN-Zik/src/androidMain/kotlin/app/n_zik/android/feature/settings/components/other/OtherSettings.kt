package app.n_zik.android.feature.settings.components.other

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
import androidx.compose.runtime.snapshotFlow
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
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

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
    var containerTopY by remember { mutableFloatStateOf(-1f) }
    var maintenanceCardTopY by remember { mutableFloatStateOf(-1f) }
    var extensionsCardTopY by remember { mutableFloatStateOf(-1f) }
    var rescueCardTopY by remember { mutableFloatStateOf(-1f) }

    LaunchedEffect(focus) {
        val target = otherSettingsFocus(focus) ?: return@LaunchedEffect
        val offset = snapshotFlow {
            val cardTopY = when (target) {
                "rescue" -> rescueCardTopY
                "extensions" -> extensionsCardTopY
                else -> maintenanceCardTopY
            }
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
        if (selectedCards == null || R.string.settings_section_service_lifetime_title in selectedCards) {
            SettingsCardSlot(R.string.settings_section_service_lifetime_title, modifier = { cardModifier(R.string.settings_section_service_lifetime_title) }) {
                OtherServiceLifetimeCard(search)
            }
        }
        if (selectedCards == null || R.string.settings_section_proxy_title in selectedCards) {
            SettingsCardSlot(R.string.settings_section_proxy_title, modifier = { cardModifier(R.string.settings_section_proxy_title) }) {
                OtherProxyCard(search)
            }
        }
        if (selectedCards == null || R.string.parental_control in selectedCards) {
            SettingsCardSlot(R.string.parental_control, modifier = { cardModifier(R.string.parental_control) }) {
                OtherParentalControlCard(search)
            }
        }
        val searchCtx_Extensions = search.inputValue.isBlank() || stringResource(R.string.modules_title).contains(search.inputValue, true) || stringResource(R.string.modules_ffmpeg).contains(search.inputValue, true) || stringResource(R.string.modules_ffmpeg_description).contains(search.inputValue, true)
        AnimatedVisibility(
            visible = (selectedCards == null || R.string.modules_title in selectedCards) && searchCtx_Extensions,
            enter = settingsCardEnter,
            exit = settingsCardExit
        ) {
            SettingsCardSlot(R.string.modules_title, modifier = { cardModifier(R.string.modules_title).onGloballyPositioned { onCardPosition("extensions", it.positionInRoot().y) } }) {
                ExtensionsSettingsCard()
            }
        }

        val searchCtx_Maintenance = search.inputValue.isBlank() || stringResource(R.string.maintenance_title).contains(search.inputValue, true) || stringResource(R.string.maintenance_open).contains(search.inputValue, true) || stringResource(R.string.maintenance_debug_logging_title).contains(search.inputValue, true) || stringResource(R.string.settings_logging_error_file_description).contains(search.inputValue, true) || stringResource(R.string.logs_action_export).contains(search.inputValue, true) || stringResource(R.string.logs_export_debug_description).contains(search.inputValue, true)
        AnimatedVisibility(
            visible = (selectedCards == null || R.string.maintenance_title in selectedCards) && searchCtx_Maintenance,
            enter = settingsCardEnter,
            exit = settingsCardExit
        ) {
            SettingsCardSlot(R.string.maintenance_title, modifier = { cardModifier(R.string.maintenance_title).onGloballyPositioned { onCardPosition("maintenance", it.positionInRoot().y) } }) {
                MaintenanceSettingsCard()
            }
        }

        val searchCtx_Rescue = search.inputValue.isBlank() || stringResource(R.string.recovery_center).contains(search.inputValue, true) || stringResource(R.string.recovery_center_description).contains(search.inputValue, true)
        AnimatedVisibility(
            visible = (selectedCards == null || R.string.recovery_center in selectedCards) && searchCtx_Rescue,
            enter = settingsCardEnter,
            exit = settingsCardExit
        ) {
            SettingsCardSlot(R.string.recovery_center, modifier = { cardModifier(R.string.recovery_center).onGloballyPositioned { onCardPosition("rescue", it.positionInRoot().y) } }) {
                RescueCenterSettingsCard()
            }
        }

        if (selectedCards == null || R.string.settings_reset in selectedCards) {
            SettingsCardSlot(R.string.settings_reset, modifier = { cardModifier(R.string.settings_reset) }) {
                OtherResetCard(search)
            }
        }
    }
}
