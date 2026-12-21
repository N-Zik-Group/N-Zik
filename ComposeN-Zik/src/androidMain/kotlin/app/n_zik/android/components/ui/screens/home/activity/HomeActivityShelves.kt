package app.n_zik.android.components.ui.screens.home.activity

import java.time.LocalDate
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
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.components.ui.screens.home.feed.sections.showHomeHistoryKey
import app.n_zik.android.components.ui.screens.home.feed.sections.showQuickAccessKey
import app.n_zik.android.components.ui.screens.home.feed.state.HomeShelfMemory
import app.n_zik.android.components.ui.screens.home.feed.state.currentHomeAccountIdentity
import app.n_zik.android.components.ui.screens.home.loading.ProgressiveShelfHost
import app.n_zik.android.components.ui.screens.home.loading.shelfResponseArrived
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutEditor
import app.n_zik.android.components.ui.screens.home.shortcuts.builtInShortcuts
import app.n_zik.android.components.ui.screens.home.shortcuts.openHomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.publishHomeShortcuts
import app.n_zik.android.components.ui.screens.home.shortcuts.rememberShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.saveShortcuts
import app.n_zik.android.components.ui.screens.home.shortcuts.selection
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.ui.screens.history.activity.HistoryActivity
import app.n_zik.android.utils.media.PlaybackSurface
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.player.forcePlay
import app.n_zik.android.utils.media.fromSurface
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.innertube.requests.HomePage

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
    val suggestions = remember(availableHome) { homeSuggestions(availableHome) }
    val account = remember(memory) { currentHomeAccountIdentity() }
    val replaced = if (preview == null) memory.replacedShortcuts.value else emptySet()
    val previous = if (preview == null) memory.previousShortcuts else emptySet()
    val owner = remember(account) { account.shortcutOwner() }
    val visibleConfig = activity?.resolvedConfig ?: config
    val pool = remember(
        activity, suggestions, isOnline, parentalControlEnabled, showQuickAccess,
        visibleConfig, context, manualRevision, replaced, previous, owner,
    ) {
        if (activity == null || !showQuickAccess) emptyList()
        else activity.selection(
            visibleConfig, context.builtInShortcuts(), suggestions, isOnline, parentalControlEnabled, manualRevision, replaced,
            previous, owner,
        )
    }
    if (preview == null && activity != null) {
        if (showQuickAccess) SideEffect { memory.recordShortcuts(visibleConfig, pool) }
        LaunchedEffect(
            profile, account, suggestions, pool, activity.library, activity.recent.firstOrNull()?.key,
            manualRevision, replaced, previous,
        ) {
            publishHomeShortcuts(context, profile, suggestions, manualRevision, replaced, previous, account)
        }
    }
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
                            onEdit = if (preview == null) ({ key ->
                                replacing = key
                                editing = true
                            }) else null,
                            onReplace = { key ->
                                if (preview == null) memory.replacedShortcuts.value += key
                            },
                            onChange = { if (preview == null) saveShortcuts(context, profile, it) },
                        )
                    }
                }
            }
            "history" -> if (showHistory && activity != null && activity.recent.isNotEmpty()) {
                item(key = sectionId, contentType = sectionId) {
                    ProgressiveShelfHost(memory.reveals, loading = historyArrival) {
                        HomeHistorySection(
                            activities = activity.recent,
                            padding = railPadding,
                            disableScrollingText = disableScrollingText,
                            onShowAll = { if (preview == null) navController.navigate(NavRoutes.history.name) },
                            onPlay = play@{ song ->
                                if (preview != null) return@play
                                binder?.stopRadio()
                                binder?.player?.forcePlay(song.asMediaItem.fromSurface(PlaybackSurface.History))
                            },
                        )
                    }
                }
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
