package app.n_zik.android.feature.settings.components.appearance.preview.store

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.archive.rememberBundledDefaultTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.pullrefresh.AppPullToRefreshBox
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
import app.n_zik.android.feature.settings.components.appearance.preview.downloads.DownloadedThemeSections
import app.n_zik.android.feature.settings.components.appearance.preview.downloads.downloadedThemeItems
import app.n_zik.android.feature.settings.components.appearance.preview.downloads.rememberDownloadedThemeSections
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
    val withdraw = rememberWithdrawalRequest(offline, ownCreatorId, profileId)
    val catalog = remember(context, offline) { themeStoreCatalog(context, offline) }
    val tabs = rememberLandingTabs(initialTab, creatorTarget, ownCreatorId, offline, onOpenCreatorProfileTarget)
    val shownTab = tabs.shown
    val tabContentModifier = tabs.modifier
    val queryState = rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var query by queryState
    val downloadQuery = rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val followingQuery = rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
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
    val saved = rememberLandingLibrary(preferences, library)
    val downloads = saved.downloads
    val downloadControl = rememberLandingDownloadControl(profileId, downloads, offline)
    val toggleFollow: (StoreAuthor) -> Unit = { saved.toggleFollow(it, ownCreatorId) }
    val toggleAlerts: (Long) -> Unit = { togglePublicationAlerts(library, it, ownCreatorId, themes) }
    val publicationAlertsFor: (Long) -> Boolean = remember(library, saved.publicationSettingVersion) {
        { id -> library.publicationsEnabled(id) }
    }
    val (creators, creatorsPending, creatorsFailed) = rememberThemeStoreCreators(catalog, retry, offline)
    val glass = rememberGlassSettings().enabled
    ObserveThemeStoreCatalogRefresh(catalogRefresh, context, profileId, owner, library, catalog, retry, offline)

    val search = rememberLandingSearch(themes, query, tag, advancedTags, section, verifiedIds)
    val showingDownloads = section?.downloaded == true || shownTab == StoreTab.Downloaded
    val downloadSections = if (showingDownloads && creatorId == null) {
        rememberDownloadedThemeSections(
            library, builtIn, downloads, themes.orEmpty(), verifiedIds, section,
            downloadQuery.value.text, downloadedTag, downloadedAdvancedTags, saved.savedOrderVersion,
        )
    } else remember { DownloadedThemeSections() }
    val authors = rememberLandingCreators(themes, creators, section, query)
    val locale = LocalConfiguration.current.locales[0]
    val creatorNameCollator = remember(locale) { java.text.Collator.getInstance(locale) }
    val labels = tabs.available.map { stringResource(it.label) }

    val themesPending = loading && themes == null
    val renderCreatorCard: @Composable (Long) -> Unit = { id ->
        CreatorCard(
            authors.profiles[id],
            authors.themes[id].orEmpty(),
            catalog,
            followed = saved.follows.any { it.githubId == id },
            official = verifiedIds?.contains(id) == true,
            onFollow = toggleFollow,
            publicationAlerts = publicationAlertsFor(id),
            canSetPublicationAlerts = themes != null,
            onTogglePublicationAlerts = { toggleAlerts(id) },
            onEditProfile = onEditCreator.takeIf { id == ownCreatorId },
        ) { onOpenCreator(id) }
    }
    val authorFade = rememberShimmerRows(authors.isPending(creatorId, themesPending, creatorsPending), 0)
    val themeFade = rememberShimmerRows(themesPending, 0)
    val gridState = rememberLazyGridState()
    val floatingBackdrop = rememberGlassFloatingActionBackdrop()
    val emptyContentHeight by rememberLandingEmptyHeight(gridState, shownTab, creatorId)

    AppPullToRefreshBox(
        isRefreshing = loading && retry > 0,
        onRefresh = {
            if (!loading) {
                expireThemeStoreReads()
                saved.refresh()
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
                activeTab = tabs.active,
                labels = labels,
                selectedTabIndex = tabs.available.indexOf(tabs.active),
                onTabSelected = tabs.select,
            )
            val retryCatalog: () -> Unit = {
                expireThemeStoreReads()
                retry++
            }
            landingSections(
                section, creatorId, shownTab, offline, { emptyContentHeight },
                creator = { id ->
                    creatorDetailItems(
                        authorFade, themeFade,
                        profileModifier = authorFade.modifier(0),
                        statusModifier = themeFade.modifier(0),
                        profile = authors.profiles[id],
                        authored = authors.themes[id].orEmpty(),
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
                        isOfficial = verifiedIds?.contains(id) == true,
                        isFollowing = { saved.follows.any { it.githubId == id } },
                        publicationAlerts = { publicationAlertsFor(id) },
                        onTogglePublicationAlerts = { toggleAlerts(id) },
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
                            onWithdraw = theme.withdrawalAction(ownCreatorId, withdraw),
                            onOpen = { onOpenTheme(theme) },
                        )
                    }
                },
                authors = {
                    themeStoreAuthors(
                        authors, queryState, authorFade, themesPending || creatorsPending,
                        failed = { creatorsFailed || themes == null },
                        emptyContentHeight = { emptyContentHeight },
                        retryCatalog = retryCatalog,
                        renderCreatorCard = renderCreatorCard,
                    )
                },
                librarySearch = {
                    landingLibrarySearch(
                        showingDownloads, downloadQuery, followingQuery, tabContentModifier, downloadSections,
                        onTagChange = { downloadedTag = it },
                        onAdvancedChange = { downloadedAdvancedTags = it },
                    )
                },
                explore = {
                    exploreThemeSearch(
                        tabContentModifier = tabContentModifier,
                        query = { query },
                        onQueryChange = { query = it },
                        tags = search.tags,
                        effectiveTag = search.effectiveTag,
                        selectedTags = search.selectedTags,
                        onTagChange = { tag = it },
                        onAdvancedTagsChange = {
                            advancedTags = it
                            tag = null
                        },
                    )
                    val hasResults = search.hasResults(authors)
                    exploreThemeStatus(
                        themeFade,
                        statusModifier = themeFade.modifier(0),
                        tabContentModifier = tabContentModifier,
                        hasThemes = { themes != null },
                        loading = { loading },
                        hasResults = hasResults,
                        hasExploreQuery = search.hasExploreQuery,
                        creatorsPending = creatorsPending,
                        query = { query.text },
                        emptyContentHeight = { emptyContentHeight },
                        onRetry = retryCatalog,
                    )
                    if (hasResults) exploreThemeItems(
                        themeModifier = tabContentModifier.then(themeFade.modifier(0)),
                        section = section,
                        isPreviewSection = search.isPreviewSection,
                        filtered = search.filtered,
                        authorIds = authors.all,
                        matchingCreators = authors.matching,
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
                        creatorCard = renderCreatorCard,
                    )
                },
                downloads = {
                    downloadedThemeItems(
                        builtIn = builtIn,
                        downloadedGroups = downloadSections.groups,
                        query = { downloadQuery.value.text },
                        verifiedIds = verifiedIds,
                        section = section,
                        emptyContentHeight = { emptyContentHeight },
                        tabContentModifier = tabContentModifier,
                        catalog = catalog,
                        glass = glass,
                        refreshVersion = { retry },
                        onSeeAll = onSeeAll,
                        onOpenTheme = onOpenTheme,
                    )
                },
                following = {
                    themeStoreFollowing(
                        query = { followingQuery.value.text },
                        follows = saved.follows,
                        ownCreatorId = ownCreatorId,
                        creatorDisplayNames = authors.names,
                        creatorNameCollator = creatorNameCollator,
                        creators = creators,
                        byAuthor = authors.themes,
                        catalog = catalog,
                        creatorsPending = creatorsPending,
                        verifiedIds = verifiedIds,
                        modifier = tabContentModifier,
                        emptyContentHeight = { emptyContentHeight },
                        toggleFollow = toggleFollow,
                        publicationAlertsFor = publicationAlertsFor,
                        canSetPublicationAlerts = { themes != null },
                        togglePublicationAlerts = toggleAlerts,
                        onOpenCreator = onOpenCreator,
                    )
                },
                publish = {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(tabContentModifier.fillMaxWidth()) {
                            ThemeStoreCreator(
                                onEditCreator, retry, themes, themesPending, creators, creatorsPending, creatorsFailed,
                                downloads.filter { it.imported && it.theme != null }, onOpenCreator, onSubmitTheme, creatorTarget,
                            )
                        }
                    }
                },
            )
        }
        GlassFloatingActions(floatingBackdrop) {
            SettingsScrollToTop(gridState, modifier = Modifier.testTag("themeStore.scrollToTop"))
        }
    }
}

private fun LazyGridScope.landingSections(
    section: ThemeStoreSection?,
    creatorId: Long?,
    shownTab: StoreTab,
    offline: Boolean,
    emptyContentHeight: () -> Dp,
    creator: LazyGridScope.(Long) -> Unit,
    authors: LazyGridScope.() -> Unit,
    librarySearch: LazyGridScope.() -> Unit,
    explore: LazyGridScope.() -> Unit,
    downloads: LazyGridScope.() -> Unit,
    following: LazyGridScope.() -> Unit,
    publish: LazyGridScope.() -> Unit,
) {
    when {
        isUnavailableOffline(offline, creatorId, section) -> item(span = { GridItemSpan(maxLineSpan) }) {
            StoreEmptyMessage(R.string.theme_store_offline_unavailable, Modifier.heightIn(min = emptyContentHeight()))
        }
        creatorId != null -> creator(creatorId)
        section == ThemeStoreSection.Authors -> authors()
        else -> {
            if (showLibrarySearch(section, shownTab)) librarySearch()
            when (if (section?.downloaded == true) StoreTab.Downloaded else shownTab) {
                StoreTab.Explore -> explore()
                StoreTab.Downloaded -> downloads()
                StoreTab.Following -> following()
                StoreTab.Creator -> publish()
            }
        }
    }
}

private fun StoreTheme.withdrawalAction(ownCreatorId: Long?, withdraw: (StoreTheme) -> Unit): (() -> Unit)? {
    if (author.githubId != ownCreatorId) return null
    return { withdraw(this) }
}

private fun LazyGridScope.themeStoreAuthors(
    authors: LandingCreators,
    queryState: MutableState<TextFieldValue>,
    authorFade: ShimmerRows,
    pending: Boolean,
    failed: () -> Boolean,
    emptyContentHeight: () -> Dp,
    retryCatalog: () -> Unit,
    renderCreatorCard: @Composable (Long) -> Unit,
) {
    var query by queryState
    val visibleAuthors = authors.visible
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
        if (pending) {
            items(5, key = { "creator-loading:$it" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "creator-placeholder" }) {
                LazyShimmer(authorFade) { CreatorCardPlaceholder() }
            }
        } else {
            item(key = "creator-list-status", span = { GridItemSpan(maxLineSpan) }) {
                Box(authorFade.modifier(0)) {
                    when {
                        failed() -> StoreCatalogFailure(retryCatalog)
                        authors.term.isNotBlank() -> {
                            SearchEmptyFeedback(query.text, empty = true, loading = forceLoadingShimmerPreview())
                            SearchEmptySpace(Modifier.heightIn(min = emptyContentHeight()))
                        }
                        else -> StoreEmptyMessage(R.string.theme_store_no_results, Modifier.heightIn(min = emptyContentHeight()))
                    }
                }
            }
        }
    }
    items(visibleAuthors, key = { "creator:$it" }, span = { GridItemSpan(maxLineSpan) }) { id ->
        Box(authorFade.modifier(0).animateItem(fadeInSpec = null)) {
            renderCreatorCard(id)
        }
    }
}

private fun LazyGridScope.landingLibrarySearch(
    downloaded: Boolean,
    downloadQuery: MutableState<TextFieldValue>,
    followingQuery: MutableState<TextFieldValue>,
    tabContentModifier: Modifier,
    downloadSections: DownloadedThemeSections,
    onTagChange: (String?) -> Unit,
    onAdvancedChange: (List<String>) -> Unit,
) {
    val query = if (downloaded) downloadQuery else followingQuery
themeStoreLibrarySearch(
    downloaded = downloaded,
        query = { query.value },
        onQueryChange = { query.value = it },
    tabContentModifier = tabContentModifier,
) {
        StoreTagFilters(downloadSections.tags, downloadSections.tag, downloadSections.selectedTags, onTagChange) {
            onAdvancedChange(it)
            onTagChange(null)
        }
    }
}

private fun showLibrarySearch(section: ThemeStoreSection?, tab: StoreTab): Boolean =
    section?.downloaded == true || (section == null && (tab == StoreTab.Downloaded || tab == StoreTab.Following))

private fun isUnavailableOffline(offline: Boolean, creatorId: Long?, section: ThemeStoreSection?): Boolean =
    offline && (creatorId != null || (section != null && !section.downloaded))

private fun togglePublicationAlerts(library: ThemeStoreLibrary, id: Long, ownCreatorId: Long?, themes: List<StoreTheme>?) {
    if (id == ownCreatorId || themes == null) return
        library.setPublicationsEnabled(id, !library.publicationsEnabled(id), themes)
}

@Composable
private fun rememberWithdrawalRequest(offline: Boolean, ownCreatorId: Long?, profileId: String): (StoreTheme) -> Unit {
    var withdrawalTheme by remember { mutableStateOf<StoreTheme?>(null) }
    withdrawalTheme?.takeIf { !offline && it.author.githubId == ownCreatorId }?.let {
        ThemeWithdrawalDialog(it, profileId) { withdrawalTheme = null }
    }
    return { withdrawalTheme = it }
}
