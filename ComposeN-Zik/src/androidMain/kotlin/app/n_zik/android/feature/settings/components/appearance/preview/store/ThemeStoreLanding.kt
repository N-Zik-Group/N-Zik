package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.content.SharedPreferences
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.archive.rememberBundledDefaultTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.pullrefresh.AppPullToRefreshBox
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.settings.components.appearance.preview.catalog.ObserveThemeStoreCatalogRefresh
import app.n_zik.android.feature.settings.components.appearance.preview.catalog.expireThemeStoreReads
import app.n_zik.android.feature.settings.components.appearance.preview.catalog.rememberThemeStoreCatalogRefresh
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorCard
import app.n_zik.android.feature.settings.components.appearance.preview.creators.StoreCatalogFailure
import app.n_zik.android.feature.settings.components.appearance.preview.creators.ThemeStoreCreator
import app.n_zik.android.feature.settings.components.appearance.preview.creators.ThemeStoreCreatorTarget
import app.n_zik.android.feature.settings.components.appearance.preview.creators.creatorDetailItems
import app.n_zik.android.feature.settings.components.appearance.preview.creators.rememberThemeStoreCreators
import app.n_zik.android.feature.settings.components.appearance.preview.creators.signedInCreatorId
import app.n_zik.android.feature.settings.components.appearance.preview.creators.themeStoreFollowing
import app.n_zik.android.feature.settings.components.appearance.preview.downloads.downloadedThemeItems
import app.n_zik.android.feature.settings.components.appearance.preview.rememberThemeStoreDownloadQueue
import app.n_zik.android.feature.settings.components.appearance.preview.submissions.ThemeWithdrawalDialog
import app.n_zik.android.feature.settings.components.common.navigation.SettingsScrollToTop

internal enum class StoreTab(val label: Int) {
    Explore(R.string.theme_store_explore),
    Downloaded(R.string.theme_store_downloaded),
    Following(R.string.theme_store_following),
    Creator(R.string.theme_store_creator),
}

@Composable
internal fun ThemeStoreLanding(
    title: String,
    padding: PaddingValues,
    section: ThemeStoreSection?,
    creatorId: Long?,
    initialTab: StoreTab,
    creatorTarget: ThemeStoreCreatorTarget?,
    onOpenCreator: (Long) -> Unit,
    onSeeAll: (ThemeStoreSection) -> Unit,
    onOpenTheme: (StoreTheme) -> Unit,
    onEditCreator: () -> Unit,
    onOpenCreatorProfileTarget: (ThemeStoreCreatorTarget) -> Unit,
    onSubmitTheme: (String) -> Unit,
) {
    val context = LocalContext.current
    val ownCreatorId = signedInCreatorId()
    val profileId = getActiveProfile(context)
    val preferences = remember(context, profileId) { context.preferences }
    val owner = remember(context, preferences, profileId) { ProfileWorkOwner.capture(context)?.takeIf { it.id == profileId } }
    val library = remember(preferences) { ThemeStoreLibrary(preferences) }
    val offline by OfflineMode.rememberEnabled()
    var withdrawalTheme by remember { mutableStateOf<StoreTheme?>(null) }
    withdrawalTheme?.takeIf { !offline && it.author.githubId == ownCreatorId }?.let {
        ThemeWithdrawalDialog(it, profileId) { withdrawalTheme = null }
    }
    val catalog = remember(context, offline) { themeStoreCatalog(context, offline) }
    val availableTabs = if (offline) listOf(StoreTab.Downloaded, StoreTab.Creator) else StoreTab.entries
    var tab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }
    var openedCreatorProfileTarget by rememberSaveable(creatorTarget) { mutableStateOf(false) }
    LaunchedEffect(tab, creatorTarget, ownCreatorId) {
        if (tab == StoreTab.Creator && ownCreatorId != null &&
            creatorTarget?.opensProfileEditor == true && !openedCreatorProfileTarget
        ) {
            openedCreatorProfileTarget = true
            onOpenCreatorProfileTarget(creatorTarget)
        }
    }
    val activeTab = tab.takeIf { it in availableTabs } ?: StoreTab.Downloaded
    val transitionEffect by rememberPreference(transitionEffectKey, TransitionEffect.Fade)
    var shownTab by remember(offline) { mutableStateOf(activeTab) }
    val tabOpacity = remember { Animatable(1f) }
    LaunchedEffect(activeTab, transitionEffect) {
        if (transitionEffect == TransitionEffect.None) {
            shownTab = activeTab
            tabOpacity.snapTo(1f)
        } else {
            if (shownTab != activeTab) {
                tabOpacity.animateTo(0f, tween(120))
                shownTab = activeTab
            }
            tabOpacity.animateTo(1f, tween(230))
        }
    }
    val tabContentModifier = Modifier.graphicsLayer { alpha = tabOpacity.value }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var downloadQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var followingQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var advancedTags by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var downloadedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var downloadedAdvancedTags by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var retry by remember { mutableIntStateOf(0) }
    val pendingReports = rememberPendingThemeStoreReports(retry)
    val builtIn = checkNotNull(rememberBundledDefaultTheme(retry))
    val verifiedIds = rememberVerifiedCreatorIds(catalog, retry)
    val catalogRefresh = rememberThemeStoreCatalogRefresh(catalog)
    val loading by catalogRefresh.loading
    val themes by catalogRefresh.themes
    val lastSync by catalogRefresh.lastSync
    var downloads by remember(library) { mutableStateOf(library.downloads()) }
    val downloadQueue = rememberThemeStoreDownloadQueue(profileId)
    val pendingDownloads by remember(downloadQueue) { downloadQueue?.activeDownloads ?: kotlinx.coroutines.flow.flowOf(emptySet<String>()) }
        .collectAsStateWithLifecycle(initialValue = emptySet(), context = NzikDispatchers.DATA)
    val downloadedIds = remember(downloads) { downloads.mapTo(mutableSetOf(), SavedTheme::id) }
    fun downloadControl(theme: StoreTheme): ThemeCardDownload {
        val id = "${theme.themeId}:${theme.revision}"
        return ThemeCardDownload(id in downloadedIds, id in pendingDownloads,
            downloadQueue?.takeIf { !offline && theme.supportAt(BuildConfig.VERSION_CODE) == StoreSupport.Supported }
                ?.let { queue -> { queue.enqueue(theme) } })
    }
    var follows by remember(library) { mutableStateOf(library.follows()) }
    var publicationSettingVersion by remember(library) { mutableIntStateOf(0) }
    DisposableEffect(preferences, library) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key.startsWith("themeStore.publications.")) publicationSettingVersion++
            follows = library.follows()
            if (key == null || key.startsWith("themeStore.download.")) downloads = library.downloads()
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val toggleFollow: (StoreAuthor) -> Unit = { author ->
        if (author.githubId != ownCreatorId) {
            val followed = library.follows().any { it.githubId == author.githubId }
            library.setFollowed(author, !followed)
            follows = library.follows()
        }
    }

    fun togglePublicationAlerts(id: Long) {
        if (id == ownCreatorId) return
        val current = themes ?: return
        library.setPublicationsEnabled(id, !library.publicationsEnabled(id), current)
    }
    val publicationAlertsFor: (Long) -> Boolean = remember(library, publicationSettingVersion) {
        { id -> library.publicationsEnabled(id) }
    }
    val (creators, creatorsPending, creatorsFailed) = rememberThemeStoreCreators(catalog, retry, offline)
    val glass = rememberGlassSettings().enabled
    ObserveThemeStoreCatalogRefresh(catalogRefresh, context, profileId, owner, library, catalog, retry, offline)

    val tags = themes.orEmpty().flatMap { it.tags }.canonicalStoreTags()
    val effectiveTag = tag?.takeIf { it in tags }
    val selectedTags = advancedTags.filter { it in tags }
    val newestFirst = remember(themes) { themes.orEmpty().mostRecentlyPublishedFirst() }
    val filtered = newestFirst.filterStoreThemes(query.text, effectiveTag)
        .filter { it.tags.canonicalStoreTags().containsAll(selectedTags) && (section?.includes(it, verifiedIds) ?: true) }
    val downloadedTags = (listOf(builtIn) + downloads).flatMap { it.theme?.tags.orEmpty() }.canonicalStoreTags()
    val effectiveDownloadedTag = downloadedTag?.takeIf { it in downloadedTags }
    val selectedDownloadedTags = downloadedAdvancedTags.filter { it in downloadedTags }
    val byAuthor = themes.orEmpty().groupBy { it.author.githubId }
    val creatorsById = remember(creators) { creators.asReversed().associateBy { it.githubId } }
    val creatorDisplayNames = remember(creators) { creators.associate { it.githubId to it.displayName } }
    val locale = LocalConfiguration.current.locales[0]
    val creatorNameCollator = remember(locale) { java.text.Collator.getInstance(locale) }
    val authorIds = (creators.map { it.githubId } + byAuthor.keys).distinct()
    val searchTerm = storeAuthorSearchTerm(query.text)
    val matchingCreators = if ((section == null || section == ThemeStoreSection.Authors) && searchTerm.isNotBlank()) authorIds.filter { id ->
        val profile = creatorsById[id]
        val login = profile?.login ?: byAuthor[id]?.firstOrNull()?.author?.login
        profile?.displayName?.matchesStoreSearchTerm(searchTerm) == true ||
            login?.matchesStoreSearchTerm(searchTerm) == true
    } else emptyList()
    val hasExploreQuery = storeExploreSearchTerm(query.text).isNotEmpty()
    val isPreviewSection = !hasExploreQuery && effectiveTag == null && selectedTags.isEmpty() && section == null
    val labels = availableTabs.map { stringResource(it.label) }

    val themesPending = loading && themes == null
    val visibleAuthors = if (searchTerm.isBlank()) authorIds else matchingCreators
    val authorPending = if (creatorId != null) creatorId !in authorIds else visibleAuthors.isEmpty()
    val authorFade = rememberShimmerRows(authorPending && (themesPending || creatorsPending), 0)
    val themeFade = rememberShimmerRows(themesPending, 0)
    val gridState = rememberLazyGridState()
    val floatingBackdrop = rememberGlassFloatingActionBackdrop()
    val density = LocalDensity.current
    val emptyContentHeight by remember(gridState, shownTab, density, creatorId) {
        derivedStateOf {
            val layout = gridState.layoutInfo
            val header = layout.visibleItemsInfo.firstOrNull { it.key == "store-header" }
            val search = layout.visibleItemsInfo.firstOrNull { it.key == "store-search" }
            val last = when {
                creatorId != null -> layout.visibleItemsInfo.firstOrNull { it.key == "creator-profile" }
                shownTab == StoreTab.Explore -> search
                else -> header
            }
            val height = if (last == null) 0 else {
                layout.viewportEndOffset - layout.afterContentPadding -
                    (last.offset.y + last.size.height + layout.mainAxisItemSpacing)
            }
            with(density) { height.coerceAtLeast(0).toDp() }
        }
    }

    AppPullToRefreshBox(
        isRefreshing = loading && retry > 0,
        onRefresh = {
            if (!loading) {
                expireThemeStoreReads()
                downloads = library.downloads()
                follows = library.follows()
                retry++
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize().glassFloatingActionContent(floatingBackdrop),
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            themeStoreGridHeader(
                title = title,
                lastSync = { lastSync },
                showTabs = section == null && creatorId == null,
                activeTab = activeTab,
                labels = labels,
                selectedTabIndex = availableTabs.indexOf(activeTab),
                onTabSelected = { tab = availableTabs[it] },
            )
            if (offline && (creatorId != null || (section != null && !section.downloaded))) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    StoreEmptyMessage(R.string.theme_store_offline_unavailable, Modifier.heightIn(min = emptyContentHeight))
                }
                return@LazyVerticalGrid
            }
            val retryCatalog = { expireThemeStoreReads(); retry++; Unit }
            if (creatorId != null) {
                creatorDetailItems(
                    authorFade, themeFade,
                    profileModifier = authorFade.modifier(0),
                    statusModifier = themeFade.modifier(0),
                    profile = creatorsById[creatorId],
                    authored = byAuthor[creatorId].orEmpty(),
                    catalog = catalog,
                    ownCreatorId = ownCreatorId,
                    query = { query },
                    onQueryChange = { query = it },
                    hasThemes = { themes != null },
                    loading = { loading },
                    themesPending = themesPending,
                    creatorsPending = creatorsPending,
                    creatorsFailed = { creatorsFailed },
                    emptyContentHeight = { emptyContentHeight },
                    isOfficial = verifiedIds?.contains(creatorId) == true,
                    isFollowing = { follows.any { it.githubId == creatorId } },
                    publicationAlerts = { publicationAlertsFor(creatorId) },
                    onTogglePublicationAlerts = { togglePublicationAlerts(creatorId) },
                    toggleFollow = toggleFollow,
                    onEditCreator = onEditCreator,
                    retryCatalog = retryCatalog,
                ) { theme ->
                    ThemeStoreCard(
                        theme, catalog, glass,
                        suspended = "${theme.themeId}:theme" in pendingReports,
                        modifier = themeFade.modifier(0).animateItem(fadeInSpec = null, fadeOutSpec = tween(150)),
                        official = verifiedIds?.contains(theme.author.githubId) == true,
                        showCatalogInfo = true,
                        refreshVersion = retry,
                        download = downloadControl(theme),
                        onWithdraw = if (theme.author.githubId == ownCreatorId) ({ withdrawalTheme = theme }) else null,
                        onOpen = { onOpenTheme(theme) },
                    )
                }
                return@LazyVerticalGrid
            }
            if (section == ThemeStoreSection.Authors) {
                item(key = "store-search", span = { GridItemSpan(maxLineSpan) }) {
                    UnifiedSearchBar(
                        input = query,
                        onInputChanged = { query = it },
                        placeholderRes = R.string.search_title,
                        modifier = Modifier.fillMaxWidth(),
                        onClear = { query = TextFieldValue() },
                        textFieldTestTag = "themeStoreAuthorsSearch",
                    )
                }
                if (visibleAuthors.isEmpty()) {
                    if (themesPending || creatorsPending) {
                        items(5, key = { "creator-loading:$it" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "creator-placeholder" }) {
                            LazyShimmer(authorFade) { CreatorCardPlaceholder() }
                        }
                    } else {
                        item(key = "creator-list-status", span = { GridItemSpan(maxLineSpan) }) {
                            Box(authorFade.modifier(0)) {
                                when {
                                    creatorsFailed || themes == null -> StoreCatalogFailure(retryCatalog)
                                    searchTerm.isNotBlank() -> {
                                        SearchEmptyFeedback(query.text, empty = true, loading = forceLoadingShimmerPreview())
                                        SearchEmptySpace(Modifier.heightIn(min = emptyContentHeight))
                                    }
                                    else -> StoreEmptyMessage(R.string.theme_store_no_results, Modifier.heightIn(min = emptyContentHeight))
                                }
                            }
                        }
                    }
                }
                items(visibleAuthors, key = { "creator:$it" }, span = { GridItemSpan(maxLineSpan) }) { id ->
                    Box(authorFade.modifier(0).animateItem(fadeInSpec = null)) {
                        CreatorCard(
                            creatorsById[id],
                            byAuthor[id].orEmpty(),
                            catalog,
                            followed = follows.any { it.githubId == id },
                            official = verifiedIds?.contains(id) == true,
                            onFollow = toggleFollow,
                            publicationAlerts = publicationAlertsFor(id),
                            canSetPublicationAlerts = themes != null,
                            onTogglePublicationAlerts = { togglePublicationAlerts(id) },
                            onEditProfile = onEditCreator.takeIf { id == ownCreatorId },
                        ) { onOpenCreator(id) }
                    }
                }
                return@LazyVerticalGrid
            }
            if (section?.downloaded == true ||
                (section == null && (shownTab == StoreTab.Downloaded || shownTab == StoreTab.Following))
            ) {
                val downloaded = section?.downloaded == true || shownTab == StoreTab.Downloaded
                themeStoreLibrarySearch(
                    downloaded = downloaded,
                    query = { if (downloaded) downloadQuery else followingQuery },
                    onQueryChange = { if (downloaded) downloadQuery = it else followingQuery = it },
                    tabContentModifier = tabContentModifier,
                ) {
                    StoreTagFilters(downloadedTags, effectiveDownloadedTag, selectedDownloadedTags, { downloadedTag = it }) {
                        downloadedAdvancedTags = it
                        downloadedTag = null
                    }
                }
            }
            when (if (section?.downloaded == true) StoreTab.Downloaded else shownTab) {
                StoreTab.Explore -> {
                    exploreThemeSearch(
                        tabContentModifier = tabContentModifier,
                        query = { query },
                        onQueryChange = { query = it },
                        tags = tags,
                        effectiveTag = effectiveTag,
                        selectedTags = selectedTags,
                        onTagChange = { tag = it },
                        onAdvancedTagsChange = {
                            advancedTags = it
                            tag = null
                        },
                    )
                    val hasResults = filtered.isNotEmpty() || matchingCreators.isNotEmpty() ||
                        (isPreviewSection && authorIds.isNotEmpty())
                    exploreThemeStatus(
                        themeFade,
                        statusModifier = themeFade.modifier(0),
                        tabContentModifier = tabContentModifier,
                        hasThemes = { themes != null },
                        loading = { loading },
                        hasResults = hasResults,
                        hasExploreQuery = hasExploreQuery,
                        creatorsPending = creatorsPending,
                        query = { query.text },
                        emptyContentHeight = { emptyContentHeight },
                        onRetry = retryCatalog,
                    )
                    if (hasResults) exploreThemeItems(
                        themeModifier = tabContentModifier.then(themeFade.modifier(0)),
                        section = section,
                        isPreviewSection = isPreviewSection,
                        filtered = filtered,
                        authorIds = authorIds,
                        matchingCreators = matchingCreators,
                        verifiedIds = verifiedIds,
                        tabContentModifier = tabContentModifier,
                        onSeeAll = onSeeAll,
                        themeCard = { theme, modifier ->
                            ThemeStoreCard(
                                theme, catalog, glass,
                                suspended = "${theme.themeId}:theme" in pendingReports,
                                official = verifiedIds?.contains(theme.author.githubId) == true,
                                modifier = modifier,
                                showCatalogInfo = true,
                                refreshVersion = retry,
                                download = downloadControl(theme),
                                onOpen = { onOpenTheme(theme) },
                            )
                        },
                        creatorCard = { id ->
                            CreatorCard(
                                creatorsById[id],
                                byAuthor[id].orEmpty(),
                                catalog,
                                followed = follows.any { it.githubId == id },
                                official = verifiedIds?.contains(id) == true,
                                onFollow = toggleFollow,
                                publicationAlerts = publicationAlertsFor(id),
                                canSetPublicationAlerts = themes != null,
                                onTogglePublicationAlerts = { togglePublicationAlerts(id) },
                                onEditProfile = onEditCreator.takeIf { id == ownCreatorId },
                            ) { onOpenCreator(id) }
                        },
                    )
                }
                StoreTab.Downloaded -> downloadedThemeItems(
                    builtIn = builtIn,
                    downloads = downloads,
                    query = { downloadQuery.text },
                    effectiveDownloadedTag = effectiveDownloadedTag,
                    selectedDownloadedTags = selectedDownloadedTags,
                    verifiedIds = verifiedIds,
                    section = section,
                    library = library,
                    themes = { themes },
                    emptyContentHeight = { emptyContentHeight },
                    tabContentModifier = tabContentModifier,
                    catalog = catalog,
                    glass = glass,
                    refreshVersion = { retry },
                    onSeeAll = onSeeAll,
                    onOpenTheme = onOpenTheme,
                )
                StoreTab.Following -> themeStoreFollowing(
                    query = { followingQuery.text },
                    follows = follows,
                    ownCreatorId = ownCreatorId,
                    creatorDisplayNames = creatorDisplayNames,
                    creatorNameCollator = creatorNameCollator,
                    creators = creators,
                    byAuthor = byAuthor,
                    catalog = catalog,
                    creatorsPending = creatorsPending,
                    verifiedIds = verifiedIds,
                    modifier = tabContentModifier,
                    emptyContentHeight = { emptyContentHeight },
                    toggleFollow = toggleFollow,
                    publicationAlertsFor = publicationAlertsFor,
                    canSetPublicationAlerts = { themes != null },
                    togglePublicationAlerts = ::togglePublicationAlerts,
                    onOpenCreator = onOpenCreator,
                )
                StoreTab.Creator -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(tabContentModifier.fillMaxWidth()) {
                        ThemeStoreCreator(onEditCreator, retry, themes, themesPending, creators, creatorsPending, creatorsFailed, downloads.filter { it.imported && it.theme != null }, onOpenCreator, onSubmitTheme, creatorTarget)
                    }
                }
            }
        }
        GlassFloatingActions(floatingBackdrop) {
            SettingsScrollToTop(gridState, modifier = Modifier.testTag("themeStore.scrollToTop"))
        }
    }
}
