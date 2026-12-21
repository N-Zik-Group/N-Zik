package app.n_zik.android.components.settings.appearance.preview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.artist.ArtistFollowButton
import app.n_zik.android.components.glass.actions.GlassFloatingActions
import app.n_zik.android.components.glass.actions.glassFloatingActionContent
import app.n_zik.android.components.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.components.glass.policy.rememberGlassStore
import app.n_zik.android.components.navigation.scaffold.Skeleton
import app.n_zik.android.components.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.components.pullrefresh.AppPullToRefreshBox
import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.archive.rememberBundledDefaultTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.expireThemeStoreReads
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorPublicationBell
import app.n_zik.android.components.settings.appearance.preview.creators.signedInCreatorId
import app.n_zik.android.components.settings.appearance.preview.format.ThemeSettings
import app.n_zik.android.components.settings.appearance.preview.format.UseThemeDefault
import app.n_zik.android.components.settings.appearance.preview.format.themeSettingNames
import app.n_zik.android.components.settings.appearance.preview.gallery.ThemeGalleryPlaceholder
import app.n_zik.android.components.settings.appearance.preview.gallery.ThemePreviewGallery
import app.n_zik.android.components.settings.appearance.preview.store.StoreIconAction
import app.n_zik.android.components.settings.appearance.preview.store.StoreLastSync
import app.n_zik.android.components.settings.appearance.preview.store.StoreLoadingLine
import app.n_zik.android.components.settings.appearance.preview.store.StoreText
import app.n_zik.android.components.settings.appearance.preview.store.ThemeStoreDetailContent
import app.n_zik.android.components.settings.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.components.settings.appearance.preview.store.canonicalStoreTags
import app.n_zik.android.components.settings.appearance.preview.store.restoredStoreDownload
import app.n_zik.android.components.settings.appearance.preview.store.storeTagLabel
import app.n_zik.android.components.settings.common.controls.OtherInfoSettingsEntry
import app.n_zik.android.components.settings.common.controls.OtherSettingsEntry
import app.n_zik.android.components.settings.common.controls.SettingsDescription
import app.n_zik.android.components.settings.common.navigation.SettingsScrollToTop
import app.n_zik.android.components.ui.buttons.UiRetryButton
import app.n_zik.android.components.ui.loading.rememberShimmerTransition
import app.n_zik.android.components.ui.screens.home.header.GlassHomeChips
import app.n_zik.android.components.ui.toggles.NzikCheckbox
import app.n_zik.android.core.navigation.currentPageNavigationEntry
import app.n_zik.android.core.navigation.navigationChromeTween
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.enums.navigation.NavigationBarPosition
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.artistThumbnailShape
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.utils.ui.shimmerEffect

@Composable
internal fun ThemeStoreDetailScreen(
    navController: NavController,
    miniPlayer: @Composable () -> Unit,
    themeId: String,
    revision: Int,
) {
    val context = LocalContext.current
    val offline by OfflineMode.rememberEnabled()
    val profileId = rememberGlassStore().profileId
    val preferences = remember(context, profileId) { context.preferences }
    val library = remember(preferences) { ThemeStoreLibrary(preferences) }
    val downloads by key(library) {
        remember(library) { library.observeDownloads() }
            .collectAsStateWithLifecycle(initialValue = library.downloads())
    }
    val initialDownload = remember(library, themeId, revision) {
        downloads.firstOrNull { it.id == "$themeId:$revision" }
    }
    var retry by remember { mutableIntStateOf(0) }
    val builtIn = rememberBundledDefaultTheme(retry, enabled = themeId == BundledThemeId)
    val localPackage = builtIn != null || initialDownload?.imported == true
    val removedLocal = initialDownload?.takeIf { saved -> saved.imported && downloads.none { it.id == saved.id } }
    val replacement = removedLocal?.restoredStoreDownload(downloads)
    val detailEntry = currentPageNavigationEntry()
        ?: remember(navController, themeId, revision) { navController.currentBackStackEntry }
    val currentEntry by navController.currentBackStackEntryAsState()
    fun leaveDetail() {
        if (navController.currentBackStackEntry !== detailEntry) return
        val previous = navController.previousBackStackEntry?.destination?.route
        if (navController.popBackStack() && previous?.startsWith(NavRoutes.themeStore.name) == true) return
        navController.navigate(NavRoutes.themeStore.name) { launchSingleTop = true }
    }
    LaunchedEffect(removedLocal, replacement, currentEntry) {
        if (removedLocal == null || detailEntry == null || currentEntry !== detailEntry) return@LaunchedEffect
        if (replacement != null) {
            val restored = checkNotNull(replacement.theme)
            navController.navigate("${NavRoutes.themeStoreDetail.name}/${restored.themeId}/${restored.revision}") {
                popUpTo(detailEntry.destination.id) { inclusive = true }
                launchSingleTop = true
            }
        } else {
            leaveDetail()
        }
    }
    val catalog = remember(context, offline, localPackage, builtIn != null) {
        themeStoreCatalog(context, offline || (localPackage && builtIn == null))
    }
    val title = stringResource(R.string.theme_store_details)
    var loading by remember { mutableStateOf(true) }
    var lastSync by remember(catalog) { mutableStateOf<Long?>(null) }
    var theme by remember(themeId, revision, library, offline) { mutableStateOf<StoreTheme?>(null) }
    LaunchedEffect(catalog, themeId, revision, library, retry, builtIn) {
        loading = true
        val id = "$themeId:$revision"
        if (localPackage) {
            theme = builtIn?.theme ?: library.download(id)?.theme
            loading = false
            return@LaunchedEffect
        }
        val catalogState = catalog.cachedState()
        catalogState?.syncedAt?.let { lastSync = it }
        val cachedLatest = catalogState?.themes?.firstOrNull { it.themeId == themeId }
        val cached = cachedLatest?.takeIf { it.revision == revision }
        val saved = library.download(id)?.theme
        if (offline) {
            theme = saved
            loading = false
            return@LaunchedEffect
        }
        if (theme == null) theme = cached ?: saved
        try {
            if ((cached == null && saved == null) || retry > 0) {
                val updated = loadDetail("catalog for theme detail") { catalog.refreshState() }
                if (updated != null) lastSync = updated.syncedAt
                val latest = if (updated == null) cachedLatest else updated.themes.firstOrNull { it.themeId == themeId }
                theme = latest?.takeIf { it.revision == revision } ?: saved ?: cached
                    ?: latest?.takeIf { revision in 1 until it.revision }?.let { catalog.publishedRevision(it, revision) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not load theme detail")
            Toaster.e(R.string.theme_store_catalog_unavailable)
        } finally {
            loading = false
        }
    }
    val floating = NavigationBarPosition.BottomFloating.isCurrent()
    val bottom = Dimensions.navBarBottomPadding(floating) + if (floating) 10.dp else 15.dp
    Skeleton(
        navController = navController,
        topInsetHandledByContent = true,
        capturePageGlassBackdrop = false,
        miniPlayer = miniPlayer,
        navBarContent = { item -> item(0, title, R.drawable.ui) },
    ) { _ ->
        val padding = rememberPageChromeContentPadding(
            PaddingValues(start = ThemeStoreGutter, end = ThemeStoreGutter, bottom = bottom),
        )
        AppPullToRefreshBox(
            isRefreshing = loading && retry > 0,
            onRefresh = { if (!loading) { expireThemeStoreReads(); retry++ } },
            modifier = Modifier.fillMaxSize(),
        ) {
            val bundledTheme = builtIn?.theme
            val selected = bundledTheme ?: theme
            val loadingBundledPreviews = bundledTheme?.previews?.isEmpty() == true
            val pending = removedLocal != null || (selected == null && loading) || loadingBundledPreviews
            val transition = rememberShimmerTransition(pending)
            transition.Content {
                if (!pending) {
                    if (selected != null) {
                        key(profileId, selected.themeId, selected.revision) {
                            val scroll = rememberLazyListState()
                            val floatingBackdrop = rememberGlassFloatingActionBackdrop()
                            ThemeStoreDetailContent(
                                theme = selected,
                                catalog = catalog,
                                library = library,
                                downloads = downloads,
                                retry = retry,
                                padding = padding,
                                profileId = profileId,
                                lastSync = lastSync,
                                localPackage = localPackage,
                                builtIn = builtIn,
                                scroll = scroll,
                                modifier = Modifier.glassFloatingActionContent(floatingBackdrop),
                                onRemoved = ::leaveDetail,
                                onRevision = { target ->
                                    navController.navigate("${NavRoutes.themeStoreDetail.name}/${selected.themeId}/$target")
                                },
                            ) {
                                if (offline) Toaster.e(R.string.theme_store_offline_unavailable)
                                else navController.navigate("${NavRoutes.themeStoreCreator.name}/${selected.author.githubId}")
                            }
                            GlassFloatingActions(floatingBackdrop) {
                                SettingsScrollToTop(scroll, modifier = Modifier.testTag("themeStore.detail.scrollToTop"))
                            }
                        }
                    } else {
                        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally) {
                            DetailHeader()
                            val message = when {
                                localPackage -> R.string.common_load_failed
                                offline -> R.string.theme_store_offline_unavailable
                                else -> R.string.theme_store_catalog_unavailable
                            }
                            SettingsDescription(stringResource(message), textAlign = TextAlign.Center)
                            if (!offline && !localPackage) {
                                UiRetryButton(onClick = { expireThemeStoreReads(); retry++ })
                            }
                        }
                    }
                }
            }
            transition.Placeholder {
                val previewedTheme = initialDownload?.theme ?: selected
                val ownsTheme = previewedTheme != null && signedInCreatorId() == previewedTheme.author.githubId
                val showSettings = previewedTheme != null && downloads.any { it.id == "${previewedTheme.themeId}:${previewedTheme.revision}" }
                ThemeDetailPlaceholder(
                    padding, previewedTheme, localPackage, lastSync,
                    showFollowActions = !ownsTheme,
                    showWithdraw = ownsTheme && !offline,
                    showSettings = showSettings,
                ) {
                    if (pending && previewedTheme != null && removedLocal == null && !loadingBundledPreviews) {
                        ThemePreviewGallery(previewedTheme, catalog, retry)
                    } else {
                        ThemeGalleryPlaceholder()
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeDetailPlaceholder(
    padding: PaddingValues,
    theme: StoreTheme?,
    localPackage: Boolean,
    lastSync: Long?,
    showFollowActions: Boolean,
    showWithdraw: Boolean,
    showSettings: Boolean,
    gallery: @Composable () -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), userScrollEnabled = false, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { DetailHeader() }
        lastSync?.let { timestamp -> item { StoreLastSync(timestamp) } }
        item { gallery() }
        item { StoreLoadingLine(theme?.title, typography().xxl.copy(fontWeight = FontWeight.Bold)) }
        item { StoreLoadingLine(theme?.description, typography().xxs, width = 0.85f, maxLines = Int.MAX_VALUE) }
        if (theme != null && theme.tags.isNotEmpty()) {
            item { ThemeDetailTags(theme, shimmer = true) {} }
        }
        item {
            Row(
                Modifier.padding(vertical = if (localPackage) 12.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Spacer(Modifier.size(40.dp).clip(artistThumbnailShape()).shimmerEffect())
                    Column(Modifier.weight(1f)) {
                        StoreLoadingLine(theme?.author?.login, typography().s.copy(fontWeight = FontWeight.Bold))
                        if (!localPackage) StoreLoadingLine(theme?.author?.login?.let { "@$it" }, typography().xs, width = 0.35f)
                    }
                }
                if (!localPackage) {
                    if (showFollowActions) {
                        ArtistFollowButton(likeState = null, onClick = {}, enabled = false)
                        CreatorPublicationBell(enabled = false, available = false, onToggle = {})
                    }
                    StoreIconAction(available = false, onClick = {}) {
                        DetailIcon(R.drawable.share_social, Modifier.size(20.dp), stringResource(R.string.theme_store_share))
                    }
                    if (showWithdraw) StoreIconAction(available = false, onClick = {}) {
                        DetailIcon(R.drawable.trash, Modifier.size(20.dp), stringResource(R.string.theme_store_withdraw))
                    }
                    if (showSettings) StoreIconAction(available = false, onClick = {}) {
                        DetailIcon(R.drawable.settings, Modifier.size(20.dp), stringResource(R.string.theme_store_update_settings))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ThemeDetailTags(theme: StoreTheme, shimmer: Boolean = false, onSelect: (String?) -> Unit) {
    GlassHomeChips<String?>(
        chips = theme.tags.canonicalStoreTags().map { it to storeTagLabel(it) },
        currentValue = null,
        onValueUpdate = onSelect,
        shimmer = shimmer,
    )
}

@Composable
internal fun DetailHeader() {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Row(
            Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DetailIcon(R.drawable.ui, Modifier.size(20.dp))
            StoreText(stringResource(R.string.theme_store_details), style = typography().xxl.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
internal fun DetailRow(title: String, icon: Int, shimmerText: Boolean = false, onClick: (() -> Unit)? = null) {
    if (onClick == null) OtherInfoSettingsEntry(title = title, text = "", icon = icon, shimmerText = shimmerText)
    else OtherSettingsEntry(title = title, text = "", icon = icon, shimmerText = shimmerText, onClick = onClick)
}

@Composable
internal fun DetailIcon(icon: Int, modifier: Modifier, label: String? = null) {
    Icon(painterResource(icon), contentDescription = label, modifier = modifier, tint = colorPalette().text)
}

@Composable
internal fun ThemeSettingsCategoryRow(
    label: Int,
    icon: Int,
    settings: ThemeSettings?,
    checked: Boolean,
    isExpanded: Boolean,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    onExpand: () -> Unit,
) {
    val enabled = settings != null
    Row(
        Modifier.fillMaxWidth().heightIn(min = 42.dp)
            .alpha(if (enabled) 1f else .45f).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        NzikCheckbox(checked, onCheckedChange = onCheckedChange, enabled = enabled)
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp)
                .clip(uiRoundnessShape())
                .clickable(enabled = enabled, onClick = onExpand),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DetailIcon(icon, Modifier.size(16.dp))
            Column(Modifier.weight(1f)) {
                StoreText(stringResource(label), style = typography().s)
                val count = settings?.let { it.plain.size + it.glass.size } ?: 0
                SettingsDescription(if (settings == null) {
                    stringResource(R.string.theme_store_group_unavailable)
                } else {
                    pluralStringResource(R.plurals.theme_store_settings_count, count, count)
                })
            }
            if (enabled) DetailIcon(
                if (isExpanded) R.drawable.chevron_up else R.drawable.chevron_down,
                Modifier.size(16.dp),
            )
        }
    }
    if (settings != null) AnimatedVisibility(
        visible = isExpanded,
        enter = fadeIn(navigationChromeTween()) + expandVertically(navigationChromeTween()),
        exit = fadeOut(navigationChromeTween()) + shrinkVertically(navigationChromeTween()),
    ) {
        val values = remember(settings) { (settings.plain + settings.glass).toList() }
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 240.dp).padding(start = 64.dp, end = 12.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(values, key = { it.first }) { (key, value) ->
                val name = (themeSettingNames[key] ?: key).readableThemeValue()
                val detail = when (value) {
                    true -> stringResource(R.string.theme_store_setting_on)
                    false -> stringResource(R.string.theme_store_setting_off)
                    UseThemeDefault -> stringResource(R.string.common_option_default)
                    is String -> value.readableThemeValue()
                    else -> value.toString()
                }
                BasicText(
                    stringResource(R.string.theme_store_setting_detail, name, detail),
                    style = typography().xxs.copy(color = colorPalette().textSecondary),
                )
            }
        }
    }
}

private val themeWordBoundary = Regex("(?<=[a-z0-9])(?=[A-Z])")

private fun String.readableThemeValue(): String =
    replace('_', ' ').replace(themeWordBoundary, " ").replaceFirstChar { it.titlecase() }

internal suspend fun <T> loadDetail(name: String, load: suspend () -> T): T? = try {
    load()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("ThemeStore").w(error, "Could not load theme %s", name)
    null
}
