package app.n_zik.android.feature.home.screen.feed.state

import app.n_zik.android.data.recommendations.currentHomeAccountIdentity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewHomePage
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

@UnstableApi
@Composable
internal fun rememberHomeFeedState(
    playEventType: PlayEventsType,
    selectedCountryCode: Countries,
    parentalControlEnabled: Boolean,
    localCount: Int,
    resetRevision: Int = 0,
): HomeFeedState {
    val preview = LocalThemePreview.current
    val profile = ImageCacheFactory.rememberArtworkProfile()
    val generation = Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA).value
    val useAuthenticatedBrowse = rememberPreference(useLoginForBrowseKey, true).value
    val account = remember(useAuthenticatedBrowse, encryptedPreferencesUpdateTrigger, generation) {
        currentHomeAccountIdentity()
    }
    val initialAccountCache = remember { HomeAccountCache() }
    val accountCache = persist("home/quickpicks/account-cache", initialAccountCache).value
    val accountData = remember(accountCache, account, profile, generation) {
        accountCache.forAccount(account, profile, generation)
    }
    val trendingList = if (preview == null) accountData.history
        else remember { mutableStateOf(ThemePreviewDemo.songs.take(8)) }
    val homePageInit = if (preview == null) accountData.homePage
        else remember { mutableStateOf<HomePage?>(themePreviewHomePage()) }

    val discoverPageResult = persist<Result<Innertube.DiscoverPage?>?>("home/quickpicks/discoveryAlbumsResult")
    val discoverPageInit = persist<Innertube.DiscoverPage?>("home/quickpicks/discoveryAlbumsInit")

    val chartsPageResult = persist<Result<Innertube.ChartsPage?>?>("home/quickpicks/chartsPageResult")
    val chartsPageInit = persist<Innertube.ChartsPage?>("home/quickpicks/chartsPageInit")

    val loadedQuickPicks = if (preview == null) accountData.historyLoaded else remember { mutableStateOf(true) }
    val loadedData = if (preview == null) accountData.loaded else remember { mutableStateOf(true) }

    val recommendations = if (preview == null) accountData.recommendations
        else remember { mutableStateOf<List<Song?>>(ThemePreviewDemo.songs.take(8)) }
    val refreshing = remember { mutableStateOf(false) }
    val refreshKey = remember { mutableIntStateOf(0) }

    val state = remember(accountData, playEventType, selectedCountryCode, parentalControlEnabled, localCount) {
        HomeFeedState(
            trendingList = trendingList,
            trending = accountData.trending,
            trendingInit = null,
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
            generation = generation,
            profile = profile,
            manualRefreshRevision = accountData.manualRefreshRevision,
            shelfMemory = accountData.shelfMemory,
            resetRevision = resetRevision,
        )
    }
    return state
}
