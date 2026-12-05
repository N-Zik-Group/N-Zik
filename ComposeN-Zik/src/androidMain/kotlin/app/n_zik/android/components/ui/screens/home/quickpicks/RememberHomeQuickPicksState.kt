package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.components.settings.appearance.preview.ThemePreviewDemo
import app.n_zik.android.components.settings.appearance.preview.themePreviewQuickPicksPage
import app.n_zik.android.compose.persist.persist
import app.n_zik.android.compose.persist.persistList
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.utils.encryptedPreferencesUpdateTrigger
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.useLoginForBrowseKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.HomePage

@UnstableApi
@Composable
internal fun rememberHomeQuickPicksState(
    playEventType: PlayEventsType,
    selectedCountryCode: Countries,
    parentalControlEnabled: Boolean,
    localCount: Int,
    resetRevision: Int = 0,
): HomeQuickPicksState {
    val preview = LocalThemePreview.current
    val trendingList = if (preview == null) persistList<Song>("home/quickpicks/trending_list")
        else remember { mutableStateOf(ThemePreviewDemo.songs.take(8)) }
    val trending = persist<Song?>("home/quickpicks/trending")
    val trendingInit = persist<Song?>(tag = "home/quickpicks/trending_init").value

    val useAuthenticatedBrowse = rememberPreference(useLoginForBrowseKey, true).value
    val account = remember(useAuthenticatedBrowse, encryptedPreferencesUpdateTrigger) {
        currentQuickPicksAccountIdentity()
    }
    val initialAccountCache = remember { QuickPicksAccountCache() }
    val accountCache = persist("home/quickpicks/account-cache", initialAccountCache).value
    val accountData = remember(accountCache, account) { accountCache.forAccount(account) }
    val homePageInit = if (preview == null) accountData.homePage
        else remember { mutableStateOf<HomePage?>(themePreviewQuickPicksPage()) }

    val discoverPageResult = persist<Result<Innertube.DiscoverPage?>?>("home/quickpicks/discoveryAlbumsResult")
    val discoverPageInit = persist<Innertube.DiscoverPage?>("home/quickpicks/discoveryAlbumsInit")

    val chartsPageResult = persist<Result<Innertube.ChartsPage?>?>("home/quickpicks/chartsPageResult")
    val chartsPageInit = persist<Innertube.ChartsPage?>("home/quickpicks/chartsPageInit")

    val loadedQuickPicks = persist("home/quickpicks/loadedQuickPicks", preview != null)
    val loadedData = if (preview == null) accountData.loaded else remember { mutableStateOf(true) }

    val recommendations = if (preview == null) accountData.recommendations
        else remember { mutableStateOf<List<Song?>>(ThemePreviewDemo.songs.take(8)) }
    val refreshing = remember { mutableStateOf(false) }
    val refreshKey = remember { mutableIntStateOf(0) }

    val state = remember(accountData, playEventType, selectedCountryCode, parentalControlEnabled, localCount) {
        HomeQuickPicksState(
            trendingList = trendingList,
            trending = trending,
            trendingInit = trendingInit,
            relatedPageResult = accountData.relatedPageResult,
            discoverPageResult = discoverPageResult,
            discoverPageInit = discoverPageInit,
            homePageResult = accountData.homePageResult,
            homePageInit = homePageInit,
            chartsPageResult = chartsPageResult,
            chartsPageInit = chartsPageInit,
            loadedQuickPicks = loadedQuickPicks,
            loadedData = loadedData,
            playEventType = playEventType,
            selectedCountryCode = selectedCountryCode,
            parentalControlEnabled = parentalControlEnabled,
            localCount = localCount,
            recommendations = recommendations,
            ytmQuickPicks = accountData.quickPicks,
            refreshing = refreshing,
            refreshKey = refreshKey,
            account = account,
            manualRefreshRevision = accountData.manualRefreshRevision,
            resetRevision = resetRevision,
        )
    }
    return state
}
