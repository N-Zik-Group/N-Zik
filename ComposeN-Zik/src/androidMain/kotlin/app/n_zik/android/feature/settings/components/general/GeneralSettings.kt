package app.n_zik.android.feature.settings.components.general

import app.n_zik.android.feature.settings.components.common.navigation.settingsTopContentPadding
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsResetRestart
import app.n_zik.android.feature.settings.components.common.reset.RestartPlayerService
import app.n_zik.android.feature.settings.components.common.reset.settingsPlayerRestartRequest

import kotlin.math.roundToInt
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.flow.first
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.navigation.AppShortcutsSettingsDialog
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlot
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.registry.visibleCardTitleRes
import app.n_zik.android.feature.settings.components.common.search.filterSettingsSearchHistory
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContent
import app.n_zik.android.feature.settings.components.common.search.settingsSearchDescription
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTitle
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference

/** Filters general settings at the card level independently of the host. */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun GeneralSettings(
    focus: String = "",
) {
    val context = LocalContext.current
    // Keep search visible from the first frame.
    val search = Search(initialVisible = true)
    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())

    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(SearchHistoryStore.PAGE_SETTINGS_GENERAL, isHistoryPaused)
    val historyMatches = filterSettingsSearchHistory(history.value, search.inputValue)
    val historyVisible = search.isFocused && historyMatches.isNotEmpty()

    fun recordSearchQuery(query: String = search.inputValue) {
        history.value = SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_GENERAL, query)
    }

    // Scroll to the Picture in picture card when the screen was opened with focus=pip
    // (spec-customizable-burger-menu: long press on the PiP burger item).
    val scrollState = rememberScrollState()
    var containerTopY by remember { mutableFloatStateOf(-1f) }
    var pipCardTopY by remember { mutableFloatStateOf(-1f) }

    LaunchedEffect(focus) {
        if (focus != "pip") return@LaunchedEffect
        // The card may be off-screen but is still laid out: wait until its position is
        // measured (read inside snapshotFlow, see the same mechanism in OtherSettings).
        val offset = snapshotFlow {
            if (pipCardTopY < 0f || containerTopY < 0f) -1f
            else pipCardTopY - containerTopY + scrollState.value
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
        settingsSearchTitle(searchFocus, R.string.settings_general_title, R.drawable.ic_launcher_monochrome)

        settingsSearchDescription(searchFocus) {
            SettingsDescription(
                text = stringResource(R.string.settings_general_page_description),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }

        // Search Section
        search.SearchBar(
            this,
            barPadding = searchFocus.barPadding,
            onSearch = { recordSearchQuery() }
        )

        SearchHistorySection(
            visible = historyVisible,
            queries = historyMatches,
            allQueries = history.value,
            onQueryClick = { search.input = TextFieldValue(it); recordSearchQuery(it); search.isFocused = false },
            onQueryDelete = {
                history.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_SETTINGS_GENERAL, it)
            },
            onQueryDeleteAll = {
                history.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_SETTINGS_GENERAL)
            }
        )

        val hasSearchResults = search.inputValue.isBlank() || visibleCardTitleRes(context, 0, search.inputValue).isNotEmpty()
        LaunchedEffect(hasSearchResults) {
            if (!hasSearchResults) scrollState.scrollTo(0)
        }
        GeneralSettingsContent(
            search = search,
            onCardPosition = { _, top -> pipCardTopY = top },
            cardsContainer = { cards -> settingsSearchContent(searchFocus, hasResults = hasSearchResults, query = search.inputValue, content = cards) },
        )

    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun GeneralSettingsContent(
    search: Search,
    selectedCards: Set<Int>? = null,
    cardModifier: @Composable (Int) -> Modifier = { Modifier },
    onCardPosition: (String, Float) -> Unit = { _, _ -> },
    cardsContainer: @Composable (@Composable () -> Unit) -> Unit = { it() },
) {
    val visibleCards = visibleCardTitleRes(LocalContext.current, 0, search.inputValue)
    val requestPlayerRestart = settingsPlayerRestartRequest()
    val onResetRestartRequired = LocalSettingsResetRestart.current ?: requestPlayerRestart
    var restartActivity by rememberSaveable { mutableStateOf(false) }
    cardsContainer {
        if (selectedCards == null || R.string.settings_languages_title in selectedCards) {
            SettingsCardSlot(R.string.settings_languages_title, modifier = { cardModifier(R.string.settings_languages_title) }) {
                GeneralLanguageCard(visible = visibleCards.contains(R.string.settings_languages_title))
            }
        }
        if (selectedCards == null || R.string.common_playback_section_title in selectedCards) {
            SettingsCardSlot(R.string.common_playback_section_title, modifier = { cardModifier(R.string.common_playback_section_title) }) {
                GeneralPlaybackCard(
                    visible = visibleCards.contains(R.string.common_playback_section_title),
                    onRestartServiceSet = requestPlayerRestart,
                )
            }
        }
        if (selectedCards == null || R.string.player_controls in selectedCards) {
            SettingsCardSlot(R.string.player_controls, modifier = { cardModifier(R.string.player_controls) }) {
                GeneralPlayerControlsCard(visible = visibleCards.contains(R.string.player_controls))
            }
        }
        if (selectedCards == null || R.string.settings_queue_management_title in selectedCards) {
            SettingsCardSlot(R.string.settings_queue_management_title, modifier = { cardModifier(R.string.settings_queue_management_title) }) {
                GeneralQueueManagementCard(
                    visible = visibleCards.contains(R.string.settings_queue_management_title),
                    onRestartServiceSet = requestPlayerRestart,
                )
            }
        }
        if (selectedCards == null || R.string.settings_app_behavior_title in selectedCards) {
            SettingsCardSlot(R.string.settings_app_behavior_title, modifier = { cardModifier(R.string.settings_app_behavior_title) }) {
                GeneralAppBehaviorCard(
                    visible = visibleCards.contains(R.string.settings_app_behavior_title),
                    onRestartServiceSet = requestPlayerRestart,
                )
            }
        }
        if (selectedCards == null || R.string.audio_effects in selectedCards) {
            SettingsCardSlot(R.string.audio_effects, modifier = { cardModifier(R.string.audio_effects) }) {
                GeneralAudioEffectsCard(
                    visible = visibleCards.contains(R.string.audio_effects),
                    onRestartServiceSet = requestPlayerRestart,
                )
            }
        }
        if (selectedCards == null || R.string.settings_gestures_title in selectedCards) {
            SettingsCardSlot(R.string.settings_gestures_title, modifier = { cardModifier(R.string.settings_gestures_title) }) {
                GeneralGesturesCard(
                    visible = visibleCards.contains(R.string.settings_gestures_title),
                )
            }
        }
        if (selectedCards == null || R.string.settings_picture_in_picture_title in selectedCards) {
            SettingsCardSlot(R.string.settings_picture_in_picture_title, modifier = { cardModifier(R.string.settings_picture_in_picture_title) }) {
                GeneralPipCard(
                    visible = visibleCards.contains(R.string.settings_picture_in_picture_title),
                    restartActivity = restartActivity,
                    onRestartActivitySet = { restartActivity = true },
                    onRestartActivityClear = { restartActivity = false },
                    onCardTopYChanged = { onCardPosition("pip", it) }
                )
            }
        }

        if (selectedCards == null || R.string.settings_launcher_shortcuts_title in selectedCards) {
            SettingsCardSlot(R.string.settings_launcher_shortcuts_title, modifier = { cardModifier(R.string.settings_launcher_shortcuts_title) }) {
                GeneralAppShortcutsCard(visible = visibleCards.contains(R.string.settings_launcher_shortcuts_title))
            }
        }

        if (selectedCards == null || R.string.settings_reset in selectedCards) {
            SettingsCardSlot(R.string.settings_reset, modifier = { cardModifier(R.string.settings_reset) }) {
                GeneralResetCard(
                    visible = visibleCards.contains(R.string.settings_reset),
                    onRestartServiceSet = onResetRestartRequired,
                )
            }
        }
    }
    AppShortcutsSettingsDialog.Render()
    if (selectedCards == null) RestartPlayerService()
}
