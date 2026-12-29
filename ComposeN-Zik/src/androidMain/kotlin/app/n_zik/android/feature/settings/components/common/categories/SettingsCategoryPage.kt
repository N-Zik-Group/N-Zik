package app.n_zik.android.feature.settings.components.common.categories

import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.policy.LocalPageNavigationEntry
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.resources.StringResourceIdentity
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.glassContentCaptureEnabled
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.pullrefresh.rememberPullRefreshOverlayInsetProvider
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.settings.components.common.controls.LocalSettingsCardSlots
import app.n_zik.android.feature.settings.components.common.controls.LocalSettingsFooterHeight
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSlots
import app.n_zik.android.feature.settings.components.common.controls.SettingsPinnedFooter
import app.n_zik.android.feature.settings.components.common.index.settingsNestedDialog
import app.n_zik.android.feature.settings.components.common.navigation.SettingsScrollToTop
import app.n_zik.android.feature.settings.components.common.navigation.SettingsSourceContent
import app.n_zik.android.feature.settings.components.common.navigation.rememberSettingsContentPadding
import app.n_zik.android.feature.settings.components.common.registry.OrganizedSettingsCategories
import app.n_zik.android.feature.settings.components.common.registry.SETTINGS_GLASS_ROUTE
import app.n_zik.android.feature.settings.components.common.registry.SettingsCardRegistryEntry
import app.n_zik.android.feature.settings.components.common.registry.SettingsCategories
import app.n_zik.android.feature.settings.components.common.registry.SettingsGlassItem
import app.n_zik.android.feature.settings.components.common.registry.SettingsPageItem
import app.n_zik.android.feature.settings.components.common.registry.SettingsThemeStoreItem
import app.n_zik.android.feature.settings.components.common.registry.cardsForCategory
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.registry.settingsSectionNavigationName
import app.n_zik.android.feature.settings.components.common.reset.RestartPlayerService
import app.n_zik.android.feature.settings.components.common.reset.settingsPlayerRestartRequest
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsResetScope
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsStorageSelection
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsCategorySearchEmptyFeedback
import app.n_zik.android.feature.settings.components.common.search.SettingsStorageSelectionSaver
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.feature.settings.components.common.search.destinationRoute
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.resolveSettingsCategorySearch
import app.n_zik.android.feature.settings.components.common.search.settingsCategorySearchRedirect
import app.n_zik.android.feature.settings.components.common.search.settingsCategorySearchResults
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.settings.components.data.rememberDataResetAction

fun settingsCardTargetId(context: Context, tab: Int, titleRes: Int): String =
    "card.$tab.${settingsSectionNavigationName(titleRes) ?: StringResourceIdentity.legacyName(context.resources.getResourceEntryName(titleRes))}"

@Composable
private fun rememberCategoryTargets(categoryId: String, target: String): SettingsTargetRegistry {
    val registry = remember(categoryId) { SettingsTargetRegistry() }
    DisposableEffect(registry, target) {
        onDispose {
            registry.nestedTarget?.nestedDestination?.let { settingsNestedDialog(it.dialogId)?.hideDialog() }
            registry.nestedTarget = null
            registry.storageProfileTarget = null
            registry.storageEntryTarget = null
            registry.storageCleanupOpened = false
        }
    }
    return registry
}

@Composable
private fun CategoryPageFooter(
    footerPadding: PaddingValues,
    backdrop: LayerBackdrop?,
    onHeight: (Int) -> Unit,
    onVisibility: (Boolean) -> Unit,
) {
    val pageEntryId = LocalPageNavigationEntry.current?.id
    val reportFooterHeight = LocalSettingsFooterHeight.current
    DisposableEffect(pageEntryId, reportFooterHeight) {
        onDispose { pageEntryId?.let { reportFooterHeight(it, 0) } }
    }
    Box(Modifier.testTag("settings.category.footer").onSizeChanged {
        onHeight(it.height)
        pageEntryId?.let { id -> reportFooterHeight(id, it.height) }
    }) {
        SettingsPinnedFooter(
            bottomSpacer = 0.dp,
            contentPadding = footerPadding,
            backdrop = backdrop,
            onVisibilityChanged = onVisibility,
        ) {
            RestartPlayerService()
        }
    }
}

@Composable
private fun categoryFooterCapture(visible: Boolean): Boolean {
    val settings = rememberGlassSettings()
    return visible && settings.usesGlassMaterial(GlassArea.SettingsCards) && glassContentCaptureEnabled(settings)
}

/** Detailed search uses the settings host graph; source content retains app-level navigation. */
@OptIn(ExperimentalAnimationApi::class, ExperimentalFoundationApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SettingsCategoryPage(
    categoryId: String,
    navController: NavController,
    target: String = "",
    parentTarget: String = "",
    onSearchResultNavigate: (String) -> Unit = { navController.navigate(it) },
) {
    val category = OrganizedSettingsCategories.firstOrNull { it.id == categoryId } ?: return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val searchInput = rememberSaveable(categoryId, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(""))
    }
    val storageSelection = rememberSaveable(categoryId, stateSaver = SettingsStorageSelectionSaver) {
        mutableStateOf<ProfileStorageIdentity?>(null)
    }
    val requestPlayerRestart = settingsPlayerRestartRequest()
    val dataReset = rememberDataResetAction(onPlayerRestartRequired = requestPlayerRestart)
    var searchTargetHandled by rememberSaveable(categoryId, target, parentTarget) { mutableStateOf(false) }
    val search = Search(initialVisible = true, inputState = searchInput)
    val contentSearch = Search(initialVisible = false)
    val searchFocus = rememberSettingsSearchFocus(search.isFocused, search.inputValue.isBlank())
    val registry = rememberCategoryTargets(categoryId, target)
    val scroll = rememberLazyListState()
    val floatingBackdrop = rememberGlassFloatingActionBackdrop()
    var pinnedFooterHeightPx by remember(categoryId) { mutableIntStateOf(0) }
    var hasPinnedFooter by remember(categoryId) { mutableStateOf(false) }
    val footerBackdrop = rememberLayerBackdrop()
    val captureFooterBackdrop = categoryFooterCapture(hasPinnedFooter)
    val footerBottomInset = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Bottom).asPaddingValues()
    val footerSidePadding = rememberPageChromeContentPadding(topInsetProvider = { 0.dp })
    val footerPadding = remember(footerSidePadding, footerBottomInset) {
        object : PaddingValues by footerSidePadding {
            override fun calculateBottomPadding() = footerBottomInset.calculateBottomPadding()
        }
    }
    val listPadding = rememberSettingsContentPadding(
        base = PaddingValues(bottom = Dimensions.bottomSpacer),
        footerBottomInset = footerBottomInset.takeIf { hasPinnedFooter },
    )
    val density = LocalDensity.current
    var listTopPx by remember { mutableFloatStateOf(0f) }
    val visibleChromeInset = rememberPullRefreshOverlayInsetProvider()
    val statusTopPx = WindowInsets.safeDrawing.getTop(density)
    val searchClearancePx by rememberUpdatedState {
        (maxOf(statusTopPx.toFloat(), with(density) { visibleChromeInset().toPx() }) - listTopPx)
            .coerceAtLeast(0f)
    }
    val searchBottomClearancePx by rememberUpdatedState {
        with(density) { listPadding.calculateBottomPadding().toPx() }
    }
    val targetScroll = remember { CategoryScrollTarget() }
    val targetScrollSpec = rememberCategoryScrollSpec(targetScroll, searchClearancePx, searchBottomClearancePx)
    val overscroll = rememberOverscrollEffect().takeIf { scroll.canScrollForward || scroll.canScrollBackward }
    val showMessage = LocalSettingsSearchMessage.current
    val unavailableMessage = stringResource(R.string.settings_target_unavailable)
    val historyPage = SearchHistoryStore.categoryPage(categoryId)
    val paused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(historyPage, paused)
    fun recordQuery(query: String = search.inputValue) {
        history.value = SearchHistoryStore.record(context.preferences, historyPage, query)
    }
    val openPage: (SettingsPageItem) -> Unit = {
        openInterfaceDestination(it, navController, onSearchResultNavigate)
    }
    val cards = remember(categoryId) { cardsForCategory(categoryId) }
    val isSearching = search.inputValue.isNotBlank()
    val showInterfaceShortcuts = categoryId == "interface" && !isSearching
    val settingsHeaderItems = if (showInterfaceShortcuts) 2 else 1
    val searchResults = resolveSettingsCategorySearch(context, categoryId, search.inputValue, isSearching) {
        storageSelection.value?.id
    }
    val (entryMatches, matches, exactInterfacePageMatches, otherInterfacePageMatches) = searchResults
    val cardRows = rememberCategoryRows(categoryId, cards, isSearching)
    val rows = cardRows.visible
    val latestRows by rememberUpdatedState(rows)
    val resetScopes = settingsCategoryResetScopes(categoryId, isSearching, cards)
    SettingsCategorySearchEmptyFeedback(search.inputValue, searchResults)
    LaunchedEffect(target, parentTarget, lifecycle) {
        if (target.isBlank() || searchTargetHandled || isSearching) return@LaunchedEffect
        val redirect = settingsCategorySearchRedirect(categoryId, target)
        if (redirect != null) {
            searchTargetHandled = true
            onSearchResultNavigate(redirect(context))
            return@LaunchedEffect
        }
        SettingsCategoryNavigation(
            context, lifecycle, categoryId, isLandscape, registry, { latestRows }, settingsHeaderItems, resetScopes, scroll,
            scrollOffset = {
                val paddingPx = with(density) { listPadding.calculateTopPadding().roundToPx() }
                paddingPx - searchClearancePx().roundToInt()
            },
            showMessage = showMessage,
            unavailableMessage = unavailableMessage,
            isHandled = { searchTargetHandled },
            onHandled = { searchTargetHandled = true },
            markTarget = targetScroll::mark,
        ).reveal(target, parentTarget)
    }
    CompositionLocalProvider(
        LocalSettingsTargets provides registry,
        LocalSettingsStorageSelection provides storageSelection.takeIf { categoryId == "data" },
        LocalBringIntoViewSpec provides targetScrollSpec,
    ) {
        Box {
            Column(Modifier.glassFloatingActionContent(floatingBackdrop).testTag("settings.category.$categoryId").background(colorPalette().background0).fillMaxWidth().fillMaxHeight()) {
                CategorySources(cardRows, contentSearch, navController, target)
                LazyColumn(
                    state = scroll,
                    contentPadding = listPadding,
                    overscrollEffect = overscroll,
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("settings.category.list.$categoryId")
                        .then(if (captureFooterBackdrop) Modifier.layerBackdrop(footerBackdrop) else Modifier)
                        .onGloballyPositioned { listTopPx = it.positionInWindow().y },
                ) {
                    item(key = "header", contentType = "header") {
                        SettingsCategoryHeader(
                            category = category,
                            search = search,
                            searchFocus = searchFocus,
                            history = history,
                            onSearch = { recordQuery() },
                            onQueryClick = {
                                search.input = TextFieldValue(it)
                                recordQuery(it)
                                search.isFocused = false
                            },
                            onQueryDelete = {
                                history.value = SearchHistoryStore.delete(context.preferences, historyPage, it)
                            },
                            onQueryDeleteAll = {
                                history.value = SearchHistoryStore.deleteAll(context.preferences, historyPage)
                            },
                        )
                    }
                    interfaceShortcutsItem(showInterfaceShortcuts, searchFocus, openPage)
                    settingsCategorySearchResults(
                        categoryId = categoryId,
                        exactPages = exactInterfacePageMatches,
                        entries = entryMatches,
                        otherPages = otherInterfacePageMatches,
                        cards = matches,
                        onPageSelected = { item ->
                            recordQuery()
                            openPage(item)
                        },
                        onEntrySelected = { entry ->
                            recordQuery()
                            onSearchResultNavigate(entry.destinationRoute(context, categoryId, storageSelection.value))
                        },
                        onCardSelected = { card ->
                            recordQuery()
                            val cardTarget = Uri.encode(settingsCardTargetId(context, card.tab, card.titleRes))
                            onSearchResultNavigate("settingsCategory/${card.categoryId()}?target=$cardTarget")
                        },
                    )
                    settingsCategoryCardItems(rows, cardRows.groupTitles, cardRows.slots, searchFocus)
                    settingsCategoryResetItem(
                        resetScopes = resetScopes,
                        target = target,
                        searchFocus = searchFocus,
                        requestPlayerRestart = requestPlayerRestart,
                        allowAllSettings = categoryId == "system",
                        dataReset = dataReset,
                    ) { tab ->
                        SettingsSourceContent(
                            tab, contentSearch, navController, setOf(R.string.settings_reset),
                            { title -> Modifier.settingsSearchTarget(settingsCardTargetId(context, tab, title)) },
                            searchTarget = "",
                        )
                    }
                }
                CategoryPageFooter(
                    footerPadding = footerPadding,
                    backdrop = footerBackdrop.takeIf { captureFooterBackdrop },
                    onHeight = { pinnedFooterHeightPx = it },
                    onVisibility = { hasPinnedFooter = it },
                )
            }
            GlassFloatingActions(floatingBackdrop) {
                SettingsScrollToTop(
                    lazyListState = scroll,
                    pinnedFooterHeightPx = pinnedFooterHeightPx.takeIf { hasPinnedFooter }?.plus(
                        with(density) { listPadding.calculateBottomPadding().roundToPx() },
                    ) ?: 0,
                    modifier = Modifier.testTag("settings.category.scrollToTop"),
                )
            }
        }
    }
}

private class CategoryScrollTarget {
    var row by mutableStateOf(false)
        private set
    var localLibrary by mutableStateOf(false)
        private set

    fun mark(row: Boolean, localLibrary: Boolean) {
        this.row = row
        this.localLibrary = localLibrary
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun rememberCategoryScrollSpec(
    target: CategoryScrollTarget,
    topClearance: () -> Float,
    bottomInset: () -> Float,
): BringIntoViewSpec {
    val searchClearancePx by rememberUpdatedState(topClearance)
    val searchBottomClearancePx by rememberUpdatedState(bottomInset)
    val defaultScrollSpec = LocalBringIntoViewSpec.current
    return remember(defaultScrollSpec, target) {
        object : BringIntoViewSpec by defaultScrollSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val clearance = if (target.row) searchClearancePx().coerceAtMost(containerSize) else 0f
                val availableSize = containerSize - clearance
                val bottomClearance = if (target.localLibrary) {
                    searchBottomClearancePx().coerceAtMost(availableSize)
                } else 0f
                val visibleSize = availableSize - bottomClearance
                if (visibleSize < containerSize && size > visibleSize) return offset - clearance
                return defaultScrollSpec.calculateScrollDistance(offset - clearance, size, visibleSize)
            }
        }
    }
}

private fun openInterfaceDestination(
    item: SettingsPageItem,
    navController: NavController,
    onSearchResultNavigate: (String) -> Unit,
) {
    when (item) {
        SettingsGlassItem -> onSearchResultNavigate(SETTINGS_GLASS_ROUTE)
        SettingsThemeStoreItem -> navController.navigate(NavRoutes.themeStore.name)
        else -> item.route?.let { navController.navigate(it) }
    }
}

private class CategoryRows(
    val groupTitles: Map<Int, Int?>,
    val selections: Map<Int, Set<Int>>,
    val slots: Map<Int, SettingsCardSlots>,
    val visible: List<Pair<Int, Int>>,
)

@Composable
private fun rememberCategoryRows(
    categoryId: String,
    cards: List<SettingsCardRegistryEntry>,
    isSearching: Boolean,
): CategoryRows {
    val groupTitles = remember(cards) { cards.associate { it.titleRes to it.groupTitleRes } }
    val titlesByTab =
        remember(cards) {
            cards.groupBy({ it.tab }, { it.titleRes }).mapValues { (_, titles) ->
                titles.filterNot { it == R.string.settings_reset }
            }
        }
    val selections = remember(titlesByTab) { titlesByTab.mapValues { it.value.toSet() } }
    val sourceTabs = titlesByTab.keys
    val slots = remember(categoryId) { sourceTabs.associateWith { SettingsCardSlots() } }
    val rows: List<Pair<Int, Int>> by remember(slots, titlesByTab, isSearching) {
        derivedStateOf {
            if (isSearching) {
                emptyList()
            } else {
                buildList {
                    for ((tab, defaults) in titlesByTab) {
                        val titles = slots.getValue(tab).titles
                        val selection = selections.getValue(tab)
                        for (title in titles.ifEmpty { defaults }) {
                            if (title in selection) add(tab to title)
                        }
                    }
                }
            }
        }
    }
    return CategoryRows(groupTitles, selections, slots, rows)
}

@OptIn(ExperimentalAnimationApi::class, ExperimentalFoundationApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CategorySources(
    rows: CategoryRows,
    contentSearch: Search,
    navController: NavController,
    target: String,
) {
    val context = LocalContext.current
    // One source composition owns shared restart state and singleton dialogs.
    rows.selections.keys.forEach { tab ->
        val selection = rows.selections.getValue(tab)
        if (selection.isEmpty()) return@forEach
        CompositionLocalProvider(
            LocalSettingsCardSlots provides rows.slots.getValue(tab),
            LocalSettingsResetScope provides (SettingsCategories.firstOrNull { it.tab == tab }?.labelRes ?: R.string.settings_category_privacy),
        ) {
            SettingsSourceContent(
                tab, contentSearch, navController, selection,
                { title -> Modifier.settingsSearchTarget(settingsCardTargetId(context, tab, title)) },
                searchTarget = target,
            )
        }
    }
}

/** Reject links to an old profile generation before any nested sheet opens. */
internal suspend fun SettingsTargetRegistry.prepareStorageSearch(
    context: Context,
    requestedTarget: String,
    route: List<String>,
    cleanup: Boolean,
): Boolean {
    val explicit = route.takeIf { it.size == 3 }?.let { ProfileStorageIdentity(it[2], it[1]) }
    if (explicit == null && !requestedTarget.startsWith("data.cache.") &&
        !requestedTarget.startsWith("embedded.auto_backup.") && !requestedTarget.startsWith("other.on_device.")
    ) return true
    storageProfileTarget = withContext(NzikDispatchers.DATA) {
        if (explicit == null) profileStorageIdentity(context, getActiveProfile(context))
        else profileStorageIdentity(context, explicit.id)?.takeIf { it == explicit }
    }
    if (explicit != null && storageProfileTarget == null) return false
    if (!cleanup) storageEntryTarget = requestedTarget
    return true
}
