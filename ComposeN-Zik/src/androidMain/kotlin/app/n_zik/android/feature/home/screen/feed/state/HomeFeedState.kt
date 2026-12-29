package app.n_zik.android.feature.home.screen.feed.state

import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.supervisorScope
import timber.log.Timber
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutMode
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.recommendations.HomeAccountIdentity
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.data.recommendations.currentHomeAccountIdentity
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.feature.home.screen.activity.HomeActivityData
import app.n_zik.android.feature.home.screen.loading.HomeLoadCoordinator
import app.n_zik.android.feature.home.screen.loading.HomeObservationOwner
import app.n_zik.android.feature.home.screen.loading.QUICK_PICKS_HOME_SECTION_TARGET
import app.n_zik.android.feature.home.screen.loading.ShelfReveals
import app.n_zik.android.feature.home.screen.loading.loadHomeFeedAttempts
import app.n_zik.android.integration.widgets.refreshQuickPicksWidget
import app.n_zik.android.integration.youtubelogin.isYouTubeLoggedIn
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.discovery.HomePage
import app.n_zik.innertube.requests.discovery.chartsPageComplete
import app.n_zik.innertube.requests.discovery.discoverPage
import app.n_zik.innertube.requests.discovery.relatedPage

@UnstableApi
internal class HomeFeedState(
    var trendingList: MutableState<List<Song>>,
    var trending: MutableState<Song?>,
    val trendingInit: Song?,
    var relatedPageResult: MutableState<Result<Innertube.RelatedPage?>?>,
    var discoverPageResult: MutableState<Result<Innertube.DiscoverPage?>?>,
    var discoverPageInit: MutableState<Innertube.DiscoverPage?>,
    var homePageResult: MutableState<Result<HomePage?>?>,
    var homePageInit: MutableState<HomePage?>,
    var chartsPageResult: MutableState<Result<Innertube.ChartsPage?>?>,
    var chartsPageInit: MutableState<Innertube.ChartsPage?>,
    var loadedQuickPicks: MutableState<Boolean>,
    var loadedData: MutableState<Boolean>,
    val playEventType: PlayEventsType,
    val selectedCountryCode: Countries,
    val parentalControlEnabled: Boolean,
    val localCount: Int,
    var recommendations: MutableState<List<Song?>>,
    var ytmQuickPicks: MutableState<List<Song>>,
    var refreshing: MutableState<Boolean>,
    var refreshKey: MutableState<Int>,
    private val account: HomeAccountIdentity = currentHomeAccountIdentity(),
    val manualRefreshRevision: MutableState<Int> = mutableIntStateOf(0),
    private val resetRevision: Int = 0,
    val shelfMemory: HomeShelfMemory = HomeShelfMemory(),
    private val profile: String = getActiveProfile(appContext()),
    private val generation: Long = Innertube.browseSessionGeneration.value,
) {
    companion object {
        // Navigation must not cancel a shared network load.
        private val loadScope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

        private val loads = HomeLoadCoordinator(loadScope)

        @VisibleForTesting
        internal suspend fun awaitSharedLoad() = loads.awaitIdle()

        private val observations = HomeObservationOwner(loadScope)
    }

    internal val source = QuickPicksRepository.Source(playEventType, localCount, parentalControlEnabled)
    private val observationToken = Any()
    private var observationActivated = false

    private data class LoadIdentity(
        val playEventType: PlayEventsType,
        val country: Countries,
        val account: HomeAccountIdentity,
        val resetRevision: Int,
        val profile: String,
        val generation: Long,
    )

    private fun loadIdentity() = LoadIdentity(playEventType, selectedCountryCode, account, resetRevision, profile, generation)

    internal fun isCurrentAccount(): Boolean = account == currentHomeAccountIdentity() &&
        generation == Innertube.browseSessionGeneration.value && profile == getActiveProfile(appContext())

    internal fun onlineRecommendationsPending(online: Boolean, loggedIn: Boolean): Boolean =
        online && (relatedPageResult.value == null ||
            (loggedIn && account.useLoginForBrowse && ytmQuickPicks.value.isEmpty() && homePageResult.value == null))

    private fun hasLoadedHome() = shouldSkipQuickPicksLoad(loadedData.value, homePageInit.value?.isComplete == true)

    private fun chartsNeedLoad() =
        chartsPageInit.value == null && chartsPageResult.value?.isSuccess != true

    private fun discoverNeedsLoad() =
        discoverPageInit.value == null && discoverPageResult.value?.isSuccess != true

    internal fun hasVisibleLoadFailure(): Boolean =
        relatedPageResult.value?.isFailure == true ||
            (homePageInit.value?.isComplete == false && homePageResult.value != null) ||
            (homePageInit.value == null && homePageResult.value?.isFailure == true) ||
            (chartsPageInit.value == null && chartsPageResult.value?.isFailure == true) ||
            (discoverPageInit.value == null && discoverPageResult.value?.isFailure == true)

    private var initialPicks: List<Song>? = null

    internal fun initialRecommendations(online: Boolean): List<Song> {
        if (manualRefreshRevision.value != 0 || resetRevision != 0 || !isCurrentAccount()) return emptyList()
        return initialPicks ?: QuickPicksRepository.currentSongs(online).also { initialPicks = it }
    }

    internal fun publishRecommendations(
        revision: Int,
        slots: List<Song?>,
        online: Boolean = NetworkQualityHelper.isNetworkConnected(appContext()),
    ) {
        synchronized(manualRefreshRevision) {
            if (revision == manualRefreshRevision.value && isCurrentAccount()) {
                recommendations.value = slots
                QuickPicksRepository.publishHome(
                    account, generation, profile, source, online, trendingList.value, slots,
                    pending = !loadedQuickPicks.value || slots.any { it == null },
                    onChanged = ::refreshQuickPicksWidget,
                )
            }
        }
    }

    private suspend fun propagateLoadCancellation(error: Throwable) {
        if (error !is CancellationException) return
        // The transport can cancel a single request while the shared Home load is still active.
        currentCoroutineContext().ensureActive()
        if (!isCurrentAccount()) throw error
    }

    suspend fun loadData(force: Boolean = false): Boolean {
        if (!isCurrentAccount()) return false
        observeLocalData()
        val loadHome = force || !hasLoadedHome()
        val loadCharts = force || chartsNeedLoad()
        val loadDiscover = force || discoverNeedsLoad()
        if (!loadHome && !loadCharts && !loadDiscover) {
            // Repair an early-ready cache whose local loaded flag was lost.
            if (trendingList.value.isNotEmpty() && !loadedQuickPicks.value) {
                loadedQuickPicks.value = true
            }
            return false
        }

        // Offline loads retain local observation and skip network phases.
        val online = NetworkQualityHelper.isNetworkConnected(appContext())

        Timber.tag("HomeFeedState").d("Starting loadData... (online=$online)")

        runCatching {
            if (online) loadOnlineSections(loadCharts, loadDiscover, loadHome, force)
        }.onFailure { e ->
            handleLoadFailure(e)
        }.onSuccess {
            // Missing online data must remain retryable; offline local loads count as done.
            loadedData.value = homePageInit.value?.isComplete == true || !online
        }
        return true
    }

    private suspend fun loadOnlineSections(
        loadCharts: Boolean,
        loadDiscover: Boolean,
        loadHome: Boolean,
        force: Boolean,
    ) = supervisorScope {
        if (loadCharts && chartsPageInit.value == null) chartsPageResult.value = null
        if (loadDiscover && discoverPageInit.value == null) discoverPageResult.value = null
        val charts = if (loadCharts) async(NzikDispatchers.DATA) {
            loadChartsPage()
        } else null
        val discover = if (loadDiscover) async(NzikDispatchers.DATA) {
            loadDiscoverPage(force)
        } else null
        if (loadHome) loadHomeShelves()
        charts?.await()
        discover?.await()
    }

    private suspend fun loadChartsPage() {
        val result = runCatching { Innertube.chartsPageComplete(countryCode = selectedCountryCode.name) }
            .getOrElse { Result.failure(it) }
        result.exceptionOrNull()?.let { propagateLoadCancellation(it) }
        if (isCurrentAccount()) {
            chartsPageResult.value = result
            if (result.isSuccess) chartsPageInit.value = result.getOrNull()
        }
    }

    private suspend fun loadDiscoverPage(force: Boolean) {
        val result = runCatching { Innertube.discoverPage(forceRefresh = force) }
            .getOrElse { Result.failure(it) }
        result.exceptionOrNull()?.let { propagateLoadCancellation(it) }
        if (isCurrentAccount()) {
            discoverPageResult.value = result
            if (result.isSuccess) discoverPageInit.value = result.getOrNull()
        }
    }

    private suspend fun handleLoadFailure(e: Throwable) {
        if (e is CancellationException) {
            // Keep the cache flags consistent after cancellation.
            Timber.tag("HomeFeedState").d("LoadData cancelled, flags reset")
            loadedData.value = false
            if (isCurrentAccount() && trendingList.value.isEmpty()) loadedQuickPicks.value = false
            currentCoroutineContext().ensureActive()
        } else {
            Timber.tag("HomeFeedState").e(e, "Failed to load Quick Picks")
            if (homePageInit.value?.isComplete != true) homePageResult.value = Result.failure(e)
            if (chartsPageResult.value == null) chartsPageResult.value = Result.failure(e)
            if (discoverPageResult.value == null) discoverPageResult.value = Result.failure(e)
            loadedData.value = false
        }
    }

    @Synchronized
    internal fun observeLocalData(restart: Boolean = false) {
        if (!observationActivated) {
            observations.claim(observationToken)
            observationActivated = true
        }
        observations.start(observationToken, restart = restart) { publication ->
            var relatedRequested = false
            source.history(Database).distinctUntilChanged().catch { error ->
                Timber.tag("HomeFeedState").w(error, "Could not read local history")
                observations.publish(publication) {
                    loadedQuickPicks.value = true
                    if (relatedPageResult.value == null) relatedPageResult.value = Result.failure(error)
                }
            }.collect { songs ->
                val previous = if (restart) emptyList() else trendingList.value.ifEmpty {
                    QuickPicksRepository.previousHistory(source)
                }
                val selected = source.select(songs, previous)
                observations.publish(publication) {
                    trendingList.value = selected
                    trending.value = selected.firstOrNull()
                    loadedQuickPicks.value = true
                }
                if (isCurrentAccount() && !relatedRequested && (restart || relatedPageResult.value == null)) {
                    relatedRequested = true
                    val related = try {
                        Innertube.relatedPage(
                            videoId = QuickPicksRepository.relatedSeed(selected),
                            setLogin = isYouTubeLoggedIn() && Innertube.useLoginForBrowse,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("HomeFeedState").w(error, "Could not load related music")
                        Result.failure(error)
                    }
                    observations.publish(publication) {
                        if (isCurrentAccount() && (related?.isSuccess == true || relatedPageResult.value?.getOrNull() == null)) {
                            relatedPageResult.value = related ?: Result.success(null)
                        }
                    }
                }
            }
        }
    }

    private suspend fun loadHomeShelves() {
        val cached = homePageInit.value
        val keepComplete = cached?.isComplete == true
        var accumulated = cached?.takeUnless { keepComplete }
        var personalized = emptyList<Innertube.SongItem>()
        val login = isYouTubeLoggedIn() && Innertube.useLoginForBrowse
        if (!keepComplete) homePageResult.value = null

        fun checkAccount() {
            if (!isCurrentAccount()) throw CancellationException("YouTube account changed")
        }

        fun publish(page: HomePage) {
            checkAccount()
            val merged = mergeHomeFeed(accumulated, page)
            accumulated = merged
            if (login) {
                personalized = mergePersonalizedPicks(personalized, page)
                if (personalized.isNotEmpty()) ytmQuickPicks.value = personalized.map { it.asSong }
            }
            if (!keepComplete) homePageInit.value = merged
        }

        var lastFailure: Throwable? = null
        loadHomeFeedAttempts {
            checkAccount()
            val result = try {
                YtMusic.getHomePage(setLogin = login, onProgress = ::publish)
            } catch (error: Exception) {
                Result.failure<HomePage>(error)
            }
            checkAccount()
            lastFailure = result.exceptionOrNull()
            lastFailure?.let { propagateLoadCancellation(it) }
            val page = result.getOrNull()
            if (page != null) publish(page)
            page?.isComplete == true
        }
        checkAccount()
        val latest = accumulated
        if (latest != null && (cached == null || shouldReplaceCachedQuickPicksHome(cached, latest))) {
            homePageInit.value = latest
            homePageResult.value = Result.success(latest)
        } else if (!keepComplete) {
            lastFailure?.let { homePageResult.value = Result.failure(it) }
        }
        Timber.tag("HomeFeedState").d("YouTube Music sections loaded: ${homePageInit.value?.sections?.size ?: 0}")
    }

    fun load(invalidate: Boolean = false) {
        observeLocalData()
        loads.request(
            identity = loadIdentity(),
            invalidate = invalidate,
            onStart = { force, manual ->
                prepareLoad(force, clearCache = invalidate, refresh = if (manual) Refresh.Manual else Refresh.Initial)
            },
        ) { force -> runLoad(force) }
    }

    private fun prepareLoad(
        force: Boolean,
        clearCache: Boolean = false,
        refresh: Refresh = Refresh.Initial,
    ) {
        if (!isCurrentAccount()) return
        val manualReset = refresh == Refresh.Manual && NetworkQualityHelper.isNetworkConnected(appContext())
        val reset = force && (clearCache || manualReset)
        if (reset) observations.fence(observationToken)
        synchronized(manualRefreshRevision) {
            Snapshot.withMutableSnapshot {
                if (force && refresh != Refresh.Reconnect) refreshKey.value++
                if (manualReset) manualRefreshRevision.value++
                if (reset) {
                    initialPicks = emptyList()
                    trendingList.value = emptyList()
                    ytmQuickPicks.value = emptyList()
                    recommendations.value = emptyList()
                    loadedQuickPicks.value = false
                    loadedData.value = false
                    relatedPageResult.value = null
                    trending.value = null
                    homePageResult.value = null
                    homePageInit.value = null
                    discoverPageResult.value = null
                    discoverPageInit.value = null
                    chartsPageResult.value = null
                    chartsPageInit.value = null
                } else if (force) {
                    if (homePageInit.value == null) homePageResult.value = null
                    if (discoverPageInit.value == null) discoverPageResult.value = null
                    if (chartsPageInit.value == null) chartsPageResult.value = null
                    if (relatedPageResult.value?.getOrNull() == null) relatedPageResult.value = null
                }
            }
        }
        observeLocalData(restart = force)
    }

    private suspend fun runLoad(force: Boolean) {
        val online = NetworkQualityHelper.isNetworkConnected(appContext())
        if (online && (force || !hasLoadedHome() || chartsNeedLoad() || discoverNeedsLoad())) {
            refreshing.value = true
        }
        try {
            loadData(force = force)
            delay(500)
        } finally {
            refreshing.value = false
        }
    }

    private enum class Refresh {
        Initial,
        Manual,
        Reconnect,
    }

    fun refresh(manual: Boolean = true) {
        observeLocalData()
        loads.request(
            identity = loadIdentity(),
            refresh = true,
            manualRefresh = manual,
            onStart = { force, manualRefresh ->
                prepareLoad(force, refresh = if (manualRefresh) Refresh.Manual else Refresh.Reconnect)
            },
        ) { force -> runLoad(force) }
    }
}

/** A loaded flag is trustworthy only while its home data is present. */
fun shouldSkipQuickPicksLoad(loadedData: Boolean, homePagePresent: Boolean): Boolean =
    loadedData && homePagePresent

internal fun countUsableQuickPicksSections(sections: List<HomePage.Section>): Int =
    sections.count { section -> section.items.any { !it?.shelfKey().isNullOrBlank() } }

internal fun shouldReplaceCachedQuickPicksHome(cached: HomePage, refreshed: HomePage): Boolean {
    if (cached.isComplete != refreshed.isComplete) return refreshed.isComplete
    val refreshedCount = countUsableQuickPicksSections(refreshed.sections)
    return refreshedCount > QUICK_PICKS_HOME_SECTION_TARGET ||
        refreshedCount >= countUsableQuickPicksSections(cached.sections)
}

internal class HomeAccountCache {
    private var owner: HomeAccountIdentity? = null
    private var ownerProfile: String? = null
    private var ownerGeneration: Long? = null
    private var data: HomeAccountData = HomeAccountData()

    fun forAccount(account: HomeAccountIdentity, profile: String = "", generation: Long = 0): HomeAccountData {
        if (owner != account || ownerProfile != profile || ownerGeneration != generation) {
            ownerProfile = profile
            ownerGeneration = generation
            owner = account
            data = HomeAccountData()
        }
        return data
    }
}

internal class HomeShelfMemory {
    var recent: HomeActivityData? = null
    var scope: List<Any?>? = null
    val replacedShortcuts = mutableStateOf<Set<String>>(emptySet())
    private var visible = emptySet<String>()
    var previousShortcuts = emptySet<String>()
        private set

    fun recordShortcuts(config: ShortcutConfig, page: List<HomeShortcut>) {
        val pinned = if (config.mode == ShortcutMode.Automatic) emptySet() else config.pins.map { it.key }.toSet()
        visible = page.filterNot { config.isDefaultPin(it) || it.key in pinned }.map { it.key }.toSet()
    }

    var reveals = ShelfReveals()
    private var revision = -1
    fun forRevision(value: Int): ShelfReveals {
        if (revision != value) {
            revision = value
            previousShortcuts = visible
            replacedShortcuts.value = emptySet()
            reveals = ShelfReveals()
        }
        return reveals
    }
}

internal class HomeAccountData {
    val history = mutableStateOf<List<Song>>(emptyList())
    val historyLoaded = mutableStateOf(false)
    val trending = mutableStateOf<Song?>(null)
    val shelfMemory = HomeShelfMemory()
    val relatedPageResult = mutableStateOf<Result<Innertube.RelatedPage?>?>(null)
    val homePageResult = mutableStateOf<Result<HomePage?>?>(null)
    val homePage = mutableStateOf<HomePage?>(null)
    val quickPicks = mutableStateOf<List<Song>>(emptyList())
    val recommendations = mutableStateOf<List<Song?>>(emptyList())
    val loaded = mutableStateOf(false)
    val manualRefreshRevision = mutableIntStateOf(0)
}
