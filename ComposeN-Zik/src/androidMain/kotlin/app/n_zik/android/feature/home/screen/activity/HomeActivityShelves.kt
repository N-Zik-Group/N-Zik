package app.n_zik.android.feature.home.screen.activity

import java.time.LocalDate
import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.rememberShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.saveShortcuts
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.recommendations.HomeAccountIdentity
import app.n_zik.android.data.recommendations.currentHomeAccountIdentity
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.history.screen.activity.HistoryActivity
import app.n_zik.android.feature.home.screen.feed.sections.showHomeHistoryKey
import app.n_zik.android.feature.home.screen.feed.sections.showQuickAccessKey
import app.n_zik.android.feature.home.screen.feed.state.HomeShelfMemory
import app.n_zik.android.feature.home.screen.loading.ProgressiveShelfHost
import app.n_zik.android.feature.home.screen.loading.shelfResponseArrived
import app.n_zik.android.feature.home.screen.shortcuts.ShortcutEditor
import app.n_zik.android.feature.home.screen.shortcuts.builtInShortcuts
import app.n_zik.android.feature.home.screen.shortcuts.openHomeShortcut
import app.n_zik.android.feature.home.screen.shortcuts.publishHomeShortcuts
import app.n_zik.android.feature.home.screen.shortcuts.selection
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.innertube.requests.discovery.HomePage

@UnstableApi
@Composable
internal fun homeActivityShelves(
    availableHome: HomePage?,
    isOnline: Boolean,
    parentalControlEnabled: Boolean,
    railPadding: PaddingValues,
    navController: NavController,
    disableScrollingText: Boolean,
    manualRevision: Int,
    memory: HomeShelfMemory,
    trendingIds: Set<String>,
): LazyListScope.(String) -> Unit {
    val binder = LocalPlayerServiceBinder.current
    val preview = LocalThemePreview.current
    val showQuickAccess by rememberPreference(showQuickAccessKey, true)
    val showHistory by rememberPreference(showHomeHistoryKey, true)
    val context = LocalContext.current
    val profile = ImageCacheFactory.rememberArtworkProfile()
    val config = if (preview == null) rememberShortcutConfig(profile) else ShortcutConfig()
    val activity = if (preview == null) rememberHomeActivity(
        profile = profile,
        memory = memory,
        manualRevision = manualRevision,
        access = showQuickAccess,
        history = showHistory,
        parental = parentalControlEnabled,
        config = config,
    ) else {
        val favorites = stringResource(R.string.library_favorites_title)
        remember(favorites) { previewHomeActivity(favorites) }
    }
    val (account, owner, visibleConfig, pool) = rememberActivitySelection(
        availableHome, memory, preview != null, activity, config, context, profile,
        isOnline, parentalControlEnabled, manualRevision,
    ) { showQuickAccess }
    var editing by remember(profile, account) { mutableStateOf(false) }
    var replacing by remember(profile, account) { mutableStateOf<String?>(null) }
    if (editing && preview == null) {
        ShortcutEditor(profile, config, replacing, onDismiss = { editing = false })
    }
    val accessArrival = shelfResponseArrived(pool)
    val historyArrival = shelfResponseArrived(activity?.recent)
    return { sectionId ->
        when (sectionId) {
            "quick_access" -> if (showQuickAccess && activity != null) {
                item(key = sectionId, contentType = sectionId) {
                    ProgressiveShelfHost(memory.reveals, loading = accessArrival) {
                        QuickAccessSection(
                            pool = pool,
                            owner = owner,
                            trendingIds = trendingIds,
                            parental = parentalControlEnabled,
                            padding = railPadding,
                            disableScrollingText = disableScrollingText,
                            onOpen = { if (preview == null) navController.openHomeShortcut(it) },
                            config = visibleConfig,
                            onEdit = if (preview == null) { key ->
                                replacing = key
                                editing = true
                            } else null,
                            onReplace = { key ->
                                if (preview == null) memory.replacedShortcuts.value += key
                            },
                            onChange = { if (preview == null) saveShortcuts(context, profile, it) },
                        )
                    }
                }
            }
            "history" -> historyShelf(
                sectionId, showHistory, activity, memory, historyArrival, railPadding, disableScrollingText,
                preview != null, navController, binder,
            )
        }
    }
}

private data class ActivitySelection(
    val account: HomeAccountIdentity,
    val owner: String?,
    val visibleConfig: ShortcutConfig,
    val pool: List<HomeShortcut>,
)

@Composable
private fun rememberActivitySelection(
    availableHome: HomePage?,
    memory: HomeShelfMemory,
    preview: Boolean,
    activity: HomeActivityData?,
    config: ShortcutConfig,
    context: Context,
    profile: String,
    isOnline: Boolean,
    parentalControlEnabled: Boolean,
    manualRevision: Int,
    showQuickAccess: () -> Boolean,
): ActivitySelection {
    val suggestions = remember(availableHome) { homeSuggestions(availableHome) }
    val account = remember(memory) { currentHomeAccountIdentity() }
    val replaced = if (!preview) memory.replacedShortcuts.value else emptySet()
    val previous = if (!preview) memory.previousShortcuts else emptySet()
    val owner = remember(account) { account.shortcutOwner() }
    val visibleConfig = activity?.resolvedConfig ?: config
    val pool = remember(
        activity, suggestions, isOnline, parentalControlEnabled, showQuickAccess(),
        visibleConfig, context, manualRevision, replaced, previous, owner,
    ) {
        if (activity == null || !showQuickAccess()) emptyList()
        else activity.selection(
            visibleConfig, context.builtInShortcuts(), suggestions, isOnline, parentalControlEnabled, manualRevision, replaced,
            previous, owner,
        )
    }
    if (!preview && activity != null) {
        if (showQuickAccess()) SideEffect { memory.recordShortcuts(visibleConfig, pool) }
        LaunchedEffect(
            profile, account, suggestions, pool, activity.library, activity.recent.firstOrNull()?.key,
            manualRevision, replaced, previous,
        ) {
            publishHomeShortcuts(context, profile, suggestions, manualRevision, replaced, previous, account)
        }
    }
    return ActivitySelection(account, owner, visibleConfig, pool)
}

@UnstableApi
private fun LazyListScope.historyShelf(
    sectionId: String,
    showHistory: Boolean,
    activity: HomeActivityData?,
    memory: HomeShelfMemory,
    historyArrival: Boolean,
    railPadding: PaddingValues,
    disableScrollingText: Boolean,
    preview: Boolean,
    navController: NavController,
    binder: PlayerServiceModern.Binder?,
) {
    if (showHistory && activity != null && activity.recent.isNotEmpty()) {
        item(key = sectionId, contentType = sectionId) {
            ProgressiveShelfHost(memory.reveals, loading = historyArrival) {
                HomeHistorySection(
                    activities = activity.recent,
                    padding = railPadding,
                    disableScrollingText = disableScrollingText,
                    onShowAll = { if (!preview) navController.navigate(NavRoutes.history.name) },
                    onPlay = play@{ song ->
                        if (preview) return@play
                        binder?.stopRadio()
                        binder?.player?.forcePlay(song.asMediaItem.fromSurface(PlaybackSurface.History))
                    },
                )
            }
        }
    }
}

private fun previewHomeActivity(favorites: String): HomeActivityData {
    val albums = ThemePreviewDemo.albums
    val recent = albums.mapIndexedNotNull { index, album ->
        val songs = ThemePreviewDemo.songsForAlbum(album.id)
        if (songs.isEmpty()) return@mapIndexedNotNull null
        HistoryActivity(
            key = album.id, day = LocalDate.now(), sourceType = "album", sourceId = album.id,
            sourceTitle = album.title, sourceThumbnail = album.thumbnailUrl,
            added = false, timestamp = -index.toLong(), songs = songs,
        )
    }
    return HomeActivityData(
        recent = recent,
        library = listOf(HomeShortcut("favorites", "", favorites)) +
            albums.map { HomeShortcut("album", it.id, it.title.orEmpty(), it.thumbnailUrl) },
    )
}
