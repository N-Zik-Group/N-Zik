package app.n_zik.android.feature.settings.components.network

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
import androidx.compose.runtime.produceState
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
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlot
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.navigation.settingsTopContentPadding
import app.n_zik.android.feature.settings.components.common.registry.visibleCardTitleRes
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsResetRestart
import app.n_zik.android.feature.settings.components.common.reset.RestartPlayerService
import app.n_zik.android.feature.settings.components.common.reset.settingsPlayerRestartRequest
import app.n_zik.android.feature.settings.components.common.search.filterSettingsSearchHistory
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContent
import app.n_zik.android.feature.settings.components.common.search.settingsSearchDescription
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTitle
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.settings.followAndroidDataSaverKey
import app.n_zik.android.data.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.saveDataWhileRoamingKey

@ExperimentalAnimationApi
@UnstableApi
@Composable
fun NetworkSettings(
    navController: NavController,
    focus: String = ""
) {
    val search = Search(initialVisible = true)
    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())
    val context = LocalContext.current

    val isHistoryPaused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(SearchHistoryStore.PAGE_SETTINGS_NETWORK, isHistoryPaused)
    val historyMatches = filterSettingsSearchHistory(history.value, search.inputValue)
    val historyVisible = search.isFocused && historyMatches.isNotEmpty()

    fun recordSearchQuery(query: String = search.inputValue) {
        history.value = SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_NETWORK, query)
    }

    val scrollState = rememberScrollState()
    var containerTopY by remember { mutableFloatStateOf(-1f) }
    var pcServerCardTopY by remember { mutableFloatStateOf(-1f) }
    var offlineCardTopY by remember { mutableFloatStateOf(-1f) }

    LaunchedEffect(focus) {
        if (focus != "pcserver" && focus != "offline") return@LaunchedEffect

        val focusedOffline = focus == "offline"
        val offset = snapshotFlow {
            val cardTopY = if (focusedOffline) offlineCardTopY else pcServerCardTopY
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
        settingsSearchTitle(searchFocus, R.string.settings_network_title, R.drawable.network)

        settingsSearchDescription(searchFocus) {
            SettingsDescription(
                text = stringResource(R.string.network_settings_description),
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
                history.value = SearchHistoryStore.delete(context.preferences, SearchHistoryStore.PAGE_SETTINGS_NETWORK, it)
            },
            onQueryDeleteAll = {
                history.value = SearchHistoryStore.deleteAll(context.preferences, SearchHistoryStore.PAGE_SETTINGS_NETWORK)
            }
        )

        val hasSearchResults = search.inputValue.isBlank() || visibleCardTitleRes(context, 6, search.inputValue).isNotEmpty()
        LaunchedEffect(hasSearchResults) {
            if (!hasSearchResults) scrollState.scrollTo(0)
        }
        NetworkSettingsContent(
            search, navController,
            onCardPosition = { id, y -> if (id == "offline") offlineCardTopY = y else pcServerCardTopY = y },
            cardsContainer = { cards -> settingsSearchContent(searchFocus, hasResults = hasSearchResults, query = search.inputValue) { cards() } }
        )


    }
}

@ExperimentalAnimationApi
@UnstableApi
@Composable
internal fun NetworkSettingsContent(
    search: Search,
    navController: NavController,
    selectedCards: Set<Int>? = null,
    cardModifier: @Composable (Int) -> Modifier = { Modifier },
    onCardPosition: (String, Float) -> Unit = { _, _ -> },
    cardsContainer: @Composable (@Composable () -> Unit) -> Unit = { it() },
    searchTarget: String = "",
) {
    val requestPlayerRestart = settingsPlayerRestartRequest()
    val onResetRestartRequired = LocalSettingsResetRestart.current ?: requestPlayerRestart
    val audioDialog = rememberSaveable { mutableStateOf(false) }
    val imageDialog = rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val forceMetered by rememberPreference(isConnectionMeteredEnabledKey, false)
    val followSaver by rememberPreference(followAndroidDataSaverKey, true)
    val saveRoaming by rememberPreference(saveDataWhileRoamingKey, true)
    val initialQuality = remember(context) { ImageCacheFactory.getCurrentNetworkQuality() to NetworkQualityHelper.restriction(context) }
    val qualityStatus by produceState(initialQuality, forceMetered, followSaver, saveRoaming) {
        while (true) {
            value = ImageCacheFactory.getCurrentNetworkQuality() to NetworkQualityHelper.restriction(context)
            delay(5000)
        }
    }
    val (networkQuality, restriction) = qualityStatus
    val connectionMetered = restriction != NetworkQualityHelper.Restriction.NONE

    cardsContainer {
        if (selectedCards == null) {
            SettingsCardSlot(R.string.network_status, modifier = { cardModifier(R.string.network_status) }) { NetworkStatusCard(networkQuality, connectionMetered) }
        }
        if (selectedCards == null || R.string.settings_network_quality_title in selectedCards) {
            SettingsCardSlot(R.string.settings_network_quality_title, modifier = { cardModifier(R.string.settings_network_quality_title) }) {
                NetworkQualityCard(search.inputValue, audioDialog, imageDialog,
                    networkQuality = networkQuality,
                    connectionMetered = connectionMetered,
                    includeDownloadQuality = selectedCards == null, onRestartRequired = requestPlayerRestart)
            }
        }
        if (selectedCards != null && R.string.settings_download_quality in selectedCards) {
            SettingsCardSlot(R.string.settings_download_quality, modifier = { cardModifier(R.string.settings_download_quality) }) {
                NetworkDownloadQualityCard(search.inputValue, connectionMetered)
            }
        }
        if (selectedCards == null || R.string.network_settings in selectedCards) {
            SettingsCardSlot(R.string.network_settings, modifier = { cardModifier(R.string.network_settings) }) { NetworkConnectionCard(search.inputValue, restriction, searchTarget) }
        }
        if (selectedCards == null || R.string.settings_network_offline_mode_label in selectedCards) {
            SettingsCardSlot(R.string.settings_network_offline_mode_label, modifier = { cardModifier(R.string.settings_network_offline_mode_label) }) { val matches = search.inputValue.isBlank() || stringResource(R.string.settings_network_offline_mode_label).contains(search.inputValue, true) || stringResource(R.string.settings_network_offline_mode_description).contains(search.inputValue, true)
                if (matches) OfflineModeSettingsCard(Modifier.onGloballyPositioned { onCardPosition("offline", it.positionInRoot().y) }) }
        }
        if (selectedCards == null || R.string.bridge_server in selectedCards) {
            SettingsCardSlot(R.string.bridge_server, modifier = { cardModifier(R.string.bridge_server) }) { NetworkServerCard(search.inputValue, navController, Modifier.onGloballyPositioned { onCardPosition("pcserver", it.positionInRoot().y) }) }
        }
        if (selectedCards == null || R.string.downloads_title in selectedCards) {
            SettingsCardSlot(R.string.downloads_title, modifier = { cardModifier(R.string.downloads_title) }) {
                NetworkDownloadCard(search.inputValue, searchTarget)
            }
        }
        if (selectedCards == null || R.string.settings_reset in selectedCards) {
            SettingsCardSlot(R.string.settings_reset, modifier = { cardModifier(R.string.settings_reset) }) {
                NetworkResetCard(search.inputValue, onResetRestartRequired)
            }
        }
        if (selectedCards == null) RestartPlayerService()
    }
}
