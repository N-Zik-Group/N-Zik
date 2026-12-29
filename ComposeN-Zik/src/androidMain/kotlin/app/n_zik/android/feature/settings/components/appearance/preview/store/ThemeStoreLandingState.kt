package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.content.SharedPreferences
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.BuildConfig
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.feature.settings.components.appearance.preview.creators.ThemeStoreCreatorTarget
import app.n_zik.android.feature.settings.components.appearance.preview.rememberThemeStoreDownloadQueue

internal class LandingTabs(
    val available: List<StoreTab>,
    val active: StoreTab,
    val shown: StoreTab,
    val modifier: Modifier,
    val select: (Int) -> Unit,
)

@Composable
internal fun rememberLandingTabs(
    initialTab: StoreTab,
    creatorTarget: ThemeStoreCreatorTarget?,
    ownCreatorId: Long?,
    offline: Boolean,
    onOpenCreatorProfileTarget: (ThemeStoreCreatorTarget) -> Unit,
): LandingTabs {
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
    return LandingTabs(availableTabs, activeTab, shownTab, tabContentModifier) { tab = availableTabs[it] }
}

internal class LandingLibrary(private val library: ThemeStoreLibrary) {
    var savedOrderVersion by mutableIntStateOf(0)
        private set
    var downloads by mutableStateOf(library.downloads())
        private set
    var follows by mutableStateOf(library.follows())
        private set
    var publicationSettingVersion by mutableIntStateOf(0)
        private set

    fun onChanged(key: String?) {
        if (key == null || key.startsWith("themeStore.publications.")) publicationSettingVersion++
        follows = library.follows()
        if (key == null || key.startsWith("themeStore.download.")) downloads = library.downloads()
        if (key == null || ThemeStoreLibrary.isDownloadPreference(key)) savedOrderVersion++
    }

    fun refresh() {
        downloads = library.downloads()
        follows = library.follows()
    }

    fun toggleFollow(author: StoreAuthor, ownCreatorId: Long?) {
        if (author.githubId != ownCreatorId) {
            val followed = library.follows().any { it.githubId == author.githubId }
            library.setFollowed(author, !followed)
            follows = library.follows()
        }
    }
}

@Composable
internal fun rememberLandingLibrary(preferences: SharedPreferences, library: ThemeStoreLibrary): LandingLibrary {
    val state = remember(library) { LandingLibrary(library) }
    DisposableEffect(preferences, library) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> state.onChanged(key) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state
}

@Composable
internal fun rememberLandingDownloadControl(
    profileId: String,
    downloads: List<SavedTheme>,
    offline: Boolean,
): (StoreTheme) -> ThemeCardDownload {
    val downloadQueue = rememberThemeStoreDownloadQueue(profileId)
    val pendingDownloads by remember(downloadQueue) { downloadQueue?.activeDownloads ?: flowOf(emptySet<String>()) }
        .collectAsStateWithLifecycle(initialValue = emptySet(), context = NzikDispatchers.DATA)
    val downloadedIds = remember(downloads) { downloads.mapTo(mutableSetOf(), SavedTheme::id) }
    return { theme ->
        val id = "${theme.themeId}:${theme.revision}"
        ThemeCardDownload(id in downloadedIds, id in pendingDownloads,
            downloadQueue?.takeIf { !offline && theme.supportAt(BuildConfig.VERSION_CODE) == StoreSupport.Supported }
                ?.let { queue -> { queue.enqueue(theme) } })
    }
}

internal class LandingCreators(
    val themes: Map<Long, List<StoreTheme>>,
    val profiles: Map<Long, CreatorProfile>,
    val names: Map<Long, String>,
    val all: List<Long>,
    val matching: List<Long>,
    val visible: List<Long>,
    val term: String,
) {
    fun isPending(creatorId: Long?, themesPending: Boolean, creatorsPending: Boolean): Boolean {
        val missing = if (creatorId != null) creatorId !in all else visible.isEmpty()
        return missing && (themesPending || creatorsPending)
    }
}

@Composable
internal fun rememberLandingCreators(
    themes: List<StoreTheme>?,
    creators: List<CreatorProfile>,
    section: ThemeStoreSection?,
    query: TextFieldValue,
): LandingCreators {
    val byAuthor = remember(themes) { themes.orEmpty().groupBy { it.author.githubId } }
    val creatorsById = remember(creators) { creators.asReversed().associateBy { it.githubId } }
    val creatorDisplayNames = remember(creators) { creators.associate { it.githubId to it.displayName } }
    val authorIds = remember(creators, byAuthor) { (creators.map { it.githubId } + byAuthor.keys).distinct() }
    val searchTerm = storeAuthorSearchTerm(query.text)
    val matchingCreators = remember(authorIds, creatorsById, byAuthor, section, searchTerm) {
        matchingCreatorIds(searchTerm, section, authorIds, creatorsById, byAuthor)
    }
    val visibleAuthors = if (searchTerm.isBlank()) authorIds else matchingCreators
    return LandingCreators(
        byAuthor, creatorsById, creatorDisplayNames, authorIds, matchingCreators, visibleAuthors, searchTerm,
    )
}

internal class LandingSearch(
    val tags: List<String>,
    val effectiveTag: String?,
    val selectedTags: List<String>,
    val filtered: List<StoreTheme>,
    val hasExploreQuery: Boolean,
    val isPreviewSection: Boolean,
) {
    fun hasResults(creators: LandingCreators): Boolean =
        filtered.isNotEmpty() || creators.matching.isNotEmpty() || (isPreviewSection && creators.all.isNotEmpty())
}

@Composable
internal fun rememberLandingSearch(
    themes: List<StoreTheme>?,
    query: TextFieldValue,
    tag: String?,
    advancedTags: List<String>,
    section: ThemeStoreSection?,
    verifiedIds: Set<Long>?,
): LandingSearch {
    val tags = remember(themes) { themes.orEmpty().flatMap { it.tags }.canonicalStoreTags() }
    val effectiveTag = tag?.takeIf { it in tags }
    val selectedTags = advancedTags.filter { it in tags }
    val newestFirst = remember(themes) { themes.orEmpty().mostRecentlyPublishedFirst() }
    val filtered = remember(newestFirst, query.text, effectiveTag, selectedTags, section, verifiedIds) {
        newestFirst.filterStoreThemes(query.text, effectiveTag, selectedTags)
            .filter { section?.includes(it, verifiedIds) ?: true }
    }
    val hasExploreQuery = storeExploreSearchTerm(query.text).isNotEmpty()
    val isPreviewSection = !hasExploreQuery && effectiveTag == null && selectedTags.isEmpty() && section == null
    return LandingSearch(tags, effectiveTag, selectedTags, filtered, hasExploreQuery, isPreviewSection)
}

@Composable
internal fun rememberLandingEmptyHeight(
    gridState: LazyGridState,
    shownTab: StoreTab,
    creatorId: Long?,
): State<Dp> {
    val density = LocalDensity.current
    return remember(gridState, shownTab, density, creatorId) {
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
}
