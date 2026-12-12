package app.n_zik.android.components.ui.screens.home.quickpicks

import kotlin.time.Duration.Companion.days

import android.annotation.SuppressLint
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

import app.n_zik.android.EXPLICIT_PREFIX
import app.n_zik.android.appContext
import app.n_zik.android.components.settings.accounts.isYouTubeLoggedIn
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.HomePage
import app.n_zik.innertube.requests.chartsPageComplete
import app.n_zik.innertube.requests.discoverPage
import app.n_zik.innertube.requests.relatedPage

@UnstableApi
internal class HomeQuickPicksState(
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
    private val account: QuickPicksAccountIdentity = currentQuickPicksAccountIdentity(),
    val manualRefreshRevision: MutableState<Int> = mutableIntStateOf(0),
    private val resetRevision: Int = 0,
) {
    companion object {
        // Navigation must not cancel a shared network load.
        private val loadScope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

        private val loads = QuickPicksLoadCoordinator(loadScope)
        private val observations = QuickPicksObservationOwner(loadScope)
    }

    private val from = 18250.days.inWholeMilliseconds
    private val observationToken = Any()
    private var observationActivated = false

    private data class LoadIdentity(
        val playEventType: PlayEventsType,
        val country: Countries,
        val account: QuickPicksAccountIdentity,
        val resetRevision: Int,
    )

    private fun loadIdentity() = LoadIdentity(playEventType, selectedCountryCode, account, resetRevision)

    internal fun isCurrentAccount(): Boolean = account == currentQuickPicksAccountIdentity()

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
            homePageInit.value?.isComplete == false ||
            (homePageInit.value == null && homePageResult.value?.isFailure == true) ||
            (chartsPageInit.value == null && chartsPageResult.value?.isFailure == true) ||
            (discoverPageInit.value == null && discoverPageResult.value?.isFailure == true)

    internal fun publishRecommendations(revision: Int, slots: List<Song?>) {
        synchronized(manualRefreshRevision) {
            if (revision == manualRefreshRevision.value && isCurrentAccount()) {
                recommendations.value = slots
            }
        }
    }

    private suspend fun propagateLoadCancellation(error: Throwable) {
        if (error !is CancellationException) return
        // The transport can cancel a single request while the shared Home load is still active.
        currentCoroutineContext().ensureActive()
        if (!isCurrentAccount()) throw error
    }

    @SuppressLint("SuspiciousIndentation")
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

        Timber.tag("HomeQuickPicksState").d("Starting loadData... (online=$online)")

        runCatching {
            var firstHomePage: YtMusic.HomeFirstPage? = null
            if (online) supervisorScope {
                if (loadCharts && chartsPageInit.value == null) chartsPageResult.value = null
                if (loadDiscover && discoverPageInit.value == null) discoverPageResult.value = null
                val chartsDeferred = if (loadCharts) async(NzikDispatchers.DATA) {
                    Innertube.chartsPageComplete(countryCode = selectedCountryCode.name)
                } else null
                val discoverDeferred = if (loadDiscover) async(NzikDispatchers.DATA) {
                    Innertube.discoverPage(forceRefresh = force)
                } else null
                val quickPicksDeferred = if (loadHome) async(NzikDispatchers.DATA) {
                    if (isCurrentAccount() && isYouTubeLoggedIn() && Innertube.useLoginForBrowse) {
                        YtMusic.getHomeFirstPage(setLogin = true).getOrThrow()
                    } else null
                } else null

                chartsDeferred?.runCatching { await() }
                    ?.onSuccess { result ->
                        result.exceptionOrNull()?.let { propagateLoadCancellation(it) }
                        chartsPageResult.value = result
                        if (result.isSuccess) {
                            chartsPageInit.value = result.getOrNull()
                            Timber.tag("HomeQuickPicksState").d("Charts loaded")
                        }
                    }
                    ?.onFailure { e ->
                        propagateLoadCancellation(e)
                        chartsPageResult.value = Result.failure(e)
                        Timber.tag("HomeQuickPicksState").w(e, "Charts load failed")
                    }

                discoverDeferred?.runCatching { await() }
                    ?.onSuccess { result ->
                        result.exceptionOrNull()?.let { propagateLoadCancellation(it) }
                        discoverPageResult.value = result
                        if (result.isSuccess) {
                            discoverPageInit.value = result.getOrNull()
                            Timber.tag("HomeQuickPicksState").d("YouTube Discovery data loaded")
                        }
                    }
                    ?.onFailure { e ->
                        propagateLoadCancellation(e)
                        discoverPageResult.value = Result.failure(e)
                        Timber.tag("HomeQuickPicksState").w(e, "Discover load failed")
                    }

                quickPicksDeferred?.runCatching { await() }
                    ?.onSuccess { page ->
                        if (isCurrentAccount()) {
                            firstHomePage = page
                            val items = page?.quickPicks.orEmpty()
                            ytmQuickPicks.value = items.map { it.asSong }
                            Timber.tag("HomeQuickPicksState").d("Lightweight Quick Picks loaded (${items.size} items)")
                        }
                    }
                    ?.onFailure { e ->
                        propagateLoadCancellation(e)
                        Timber.tag("HomeQuickPicksState").w(e, "Quick picks load failed")
                    }
            }

            // Retry incomplete home data, preserving its existing merge order.
            if (online && loadHome) {
                val cachedHome = homePageInit.value
                val replacingCachedHome = cachedHome?.isComplete == true
                var cumulativeSections = if (replacingCachedHome) emptyList() else homePageInit.value?.sections.orEmpty()
                var cumulativeChips = if (replacingCachedHome) emptyList() else homePageInit.value?.chips.orEmpty()
                var refreshedHome: HomePage? = null
                var reachedEnd = false
                var latestResult: Result<HomePage>? = null
                loadQuickPicksHomeAttempts {
                    if (!isCurrentAccount()) throw CancellationException("YouTube account changed")
                    val firstPage = firstHomePage
                    firstHomePage = null
                    val useLogin = isYouTubeLoggedIn() && Innertube.useLoginForBrowse
                    val result = YtMusic.getHomePage(
                        setLogin = useLogin,
                        firstPage = firstPage,
                    )
                    if (!isCurrentAccount()) throw CancellationException("YouTube account changed")
                    result.exceptionOrNull()?.let { propagateLoadCancellation(it) }
                    latestResult = result
                    result.getOrNull()?.let { page ->
                        if (useLogin && ytmQuickPicks.value.isEmpty()) {
                            ytmQuickPicks.value = page.sections
                                .firstOrNull { it.title.contains("Quick picks", ignoreCase = true) }
                                ?.items?.filterIsInstance<Innertube.SongItem>()?.map { it.asSong }.orEmpty()
                        }
                        val newSections = mutableListOf<HomePage.Section>()
                        val existingSections = cumulativeSections.toMutableList()

                        page.sections.forEach { newSection ->
                            if (newSection.title.contains("Quick picks", ignoreCase = true)) return@forEach

                            val index = existingSections.indexOfFirst { it.title == newSection.title }
                            if (index != -1) {
                                val existing = existingSections[index]
                                val mergedItems = (existing.items + newSection.items)
                                    .filterNotNull()
                                    .distinctBy { it.key }
                                existingSections[index] = existing.copy(items = mergedItems)
                            } else {
                                newSections.add(newSection)
                            }
                        }

                        cumulativeSections = existingSections + newSections
                        cumulativeChips = (cumulativeChips + (page.chips ?: emptyList())).distinctBy { it.title }
                        reachedEnd = reachedEnd || page.isComplete
                        refreshedHome = HomePage(cumulativeSections, cumulativeChips, isComplete = reachedEnd)
                    }
                    if (reachedEnd) countUsableQuickPicksSections(cumulativeSections) else 0
                }

                refreshedHome?.takeIf { cachedHome == null || shouldReplaceCachedQuickPicksHome(cachedHome, it) }?.let { page ->
                    homePageResult.value = Result.success(page)
                    homePageInit.value = page
                }
                if (homePageInit.value == null) homePageResult.value = latestResult
                Timber.tag("HomeQuickPicksState").d("YouTube Music sections loaded: ${homePageInit.value?.sections?.size ?: 0}")
            }

        }.onFailure { e ->
            if (e is CancellationException) {
                // Keep the cache flags consistent after cancellation.
                Timber.tag("HomeQuickPicksState").d("LoadData cancelled, flags reset")
                loadedData.value = false
                if (isCurrentAccount() && trendingList.value.isEmpty()) loadedQuickPicks.value = false
                currentCoroutineContext().ensureActive()
            } else {
                Timber.tag("HomeQuickPicksState").e(e, "Failed to load Quick Picks")
                if (homePageInit.value == null) homePageResult.value = Result.failure(e)
                if (chartsPageResult.value == null) chartsPageResult.value = Result.failure(e)
                if (discoverPageResult.value == null) discoverPageResult.value = Result.failure(e)
                loadedData.value = false
            }
        }.onSuccess {
            // Missing online data must remain retryable; offline local loads count as done.
            loadedData.value = homePageInit.value?.isComplete == true || !online
        }
        return true
    }

    @Synchronized
    internal fun observeLocalData(restart: Boolean = false) {
        if (!observationActivated) {
            observations.claim(observationToken)
            observationActivated = true
        }
        observations.start(observationToken, restart = restart) { publication ->
            var relatedRequested = false
            val songsFlow = when (playEventType) {
                PlayEventsType.MostPlayed -> Database.eventTable
                    .findSongsMostPlayedBetween(from = from, limit = localCount)
                PlayEventsType.LastPlayed -> Database.eventTable.findSongsLastPlayed(limit = localCount)
                PlayEventsType.CasualPlayed -> Database.eventTable
                    .findSongsMostPlayedBetween(from = 0, limit = 100)
            }
            songsFlow.distinctUntilChanged().catch { error ->
                Timber.tag("HomeQuickPicksState").w(error, "Could not read local history")
                observations.publish(publication) {
                    loadedQuickPicks.value = true
                    if (relatedPageResult.value == null) relatedPageResult.value = Result.failure(error)
                }
            }.collect { songs ->
                val filtered = songs.distinctBy { it.id }
                    .filter { !parentalControlEnabled || !it.title.startsWith(EXPLICIT_PREFIX, true) }
                val selected = if (playEventType == PlayEventsType.CasualPlayed) {
                    filtered.shuffled().take(localCount)
                } else filtered.take(localCount)
                observations.publish(publication) {
                    trendingList.value = selected
                    trending.value = selected.firstOrNull()
                    loadedQuickPicks.value = true
                }
                if (isCurrentAccount() && !relatedRequested && (restart || relatedPageResult.value == null)) {
                    relatedRequested = true
                    val related = try {
                        Innertube.relatedPage(
                            videoId = selected.firstOrNull { !it.isLocal }?.id ?: "4NRXx6U8ABQ",
                            setLogin = isYouTubeLoggedIn() && Innertube.useLoginForBrowse,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("HomeQuickPicksState").w(error, "Could not load related music")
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
    sections.count { section -> section.items.any { !it?.key.isNullOrBlank() } }

internal fun shouldReplaceCachedQuickPicksHome(cached: HomePage, refreshed: HomePage): Boolean {
    if (cached.isComplete != refreshed.isComplete) return refreshed.isComplete
    val refreshedCount = countUsableQuickPicksSections(refreshed.sections)
    return refreshedCount > QUICK_PICKS_HOME_SECTION_TARGET ||
        refreshedCount >= countUsableQuickPicksSections(cached.sections)
}

internal fun currentQuickPicksAccountIdentity(): QuickPicksAccountIdentity {
    val session = Innertube.youtubeSessionSnapshot()
    return quickPicksAccountIdentity(
        session.cookie.orEmpty(), Innertube.useLoginForBrowse, session.dataSyncId, session.authUser,
    )
}

internal class QuickPicksAccountCache {
    private var owner: QuickPicksAccountIdentity? = null
    private var data: QuickPicksAccountData = QuickPicksAccountData()

    fun forAccount(account: QuickPicksAccountIdentity): QuickPicksAccountData {
        if (owner != account) {
            owner = account
            data = QuickPicksAccountData()
        }
        return data
    }
}

internal class QuickPicksAccountData {
    val relatedPageResult = mutableStateOf<Result<Innertube.RelatedPage?>?>(null)
    val homePageResult = mutableStateOf<Result<HomePage?>?>(null)
    val homePage = mutableStateOf<HomePage?>(null)
    val quickPicks = mutableStateOf<List<Song>>(emptyList())
    val recommendations = mutableStateOf<List<Song?>>(emptyList())
    val loaded = mutableStateOf(false)
    val manualRefreshRevision = mutableIntStateOf(0)
}
