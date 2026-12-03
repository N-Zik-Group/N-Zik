package app.n_zik.android.components.settings.common

import android.content.res.Configuration
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.navigation.rememberPageChromeContentPadding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.components.glass.GlassFloatingActions
import app.n_zik.android.components.glass.glassFloatingActionContent
import app.n_zik.android.components.glass.rememberGlassFloatingActionBackdrop
import app.n_zik.android.components.pullrefresh.rememberPullRefreshOverlayInsetProvider
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.pauseSearchHistoryKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.glassContentCaptureEnabled
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.components.search.SearchHistorySection
import app.n_zik.android.components.search.SearchHistoryStore
import app.n_zik.android.components.search.rememberSearchHistory
import app.n_zik.android.components.settings.about.AboutSettingsContent
import app.n_zik.android.components.settings.accounts.AccountsSettingsContent
import app.n_zik.android.components.settings.ai.AIRecommendationSettingsContent
import app.n_zik.android.components.settings.appearance.AppearanceSettingsContent
import app.n_zik.android.components.settings.appearance.appearanceBehaviorSearchFallback
import app.n_zik.android.components.settings.data.DataSettingsContent
import app.n_zik.android.components.settings.data.isStorageCleanupSearchTarget
import app.n_zik.android.components.settings.data.rememberDataResetAction
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.navigation.LocalPageNavigationEntry
import app.n_zik.android.core.profiles.profileStorageIdentity
import app.n_zik.android.core.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.enums.ColorPaletteName
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.enums.PlayerType
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.withContext
import app.n_zik.android.components.settings.general.GeneralSettingsContent
import app.n_zik.android.components.settings.network.NetworkSettingsContent
import app.n_zik.android.components.settings.other.OtherSettingsContent
import app.n_zik.android.components.settings.privacy.PermissionUsageSettingsCard
import app.n_zik.android.components.settings.privacy.PrivacyScreenCaptureCard
import app.n_zik.android.components.settings.ui.UiSettingsContent
import app.n_zik.android.components.tab.Search
import app.n_zik.android.themed.n_zik.screen.player.readPlayerActionBarTopSlots
import app.n_zik.android.utils.StringResourceIdentity
import app.n_zik.android.utils.enableQuickPicksPageKey
import app.n_zik.android.utils.expandedplayerKey
import app.n_zik.android.utils.expandedplayertoggleKey
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.playerTypeKey
import app.n_zik.android.utils.showTipsKey
import app.n_zik.android.utils.showlyricsthumbnailKey
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.useSystemFontKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

private const val STORAGE_CLEANUP_SEARCH_TIMEOUT_MS = 5_000L

fun settingsCardTargetId(context: android.content.Context, tab: Int, titleRes: Int): String =
    "card.$tab.${settingsSectionNavigationName(titleRes) ?: StringResourceIdentity.legacyName(context.resources.getResourceEntryName(titleRes))}"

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
    val scroll = rememberLazyListState()
    val floatingBackdrop = rememberGlassFloatingActionBackdrop()
    var pinnedFooterHeightPx by remember(categoryId) { mutableIntStateOf(0) }
    var hasPinnedFooter by remember(categoryId) { mutableStateOf(false) }
    val pageEntryId = LocalPageNavigationEntry.current?.id
    val reportFooterHeight = LocalSettingsFooterHeight.current
    DisposableEffect(pageEntryId, reportFooterHeight) {
        onDispose { pageEntryId?.let { reportFooterHeight(it, 0) } }
    }
    val footerGlass = rememberGlassSettings()
    val footerBackdrop = rememberLayerBackdrop()
    val captureFooterBackdrop = hasPinnedFooter && footerGlass.usesGlassMaterial(GlassArea.SettingsCards) &&
        glassContentCaptureEnabled(footerGlass)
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
    var targetingListRow by remember { mutableStateOf(false) }
    var targetingLocalLibraryPrerequisite by remember { mutableStateOf(false) }
    val defaultScrollSpec = LocalBringIntoViewSpec.current
    val targetScrollSpec = remember(defaultScrollSpec) {
        object : BringIntoViewSpec by defaultScrollSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val clearance = if (targetingListRow) searchClearancePx().coerceAtMost(containerSize) else 0f
                val availableSize = containerSize - clearance
                val bottomClearance = if (targetingLocalLibraryPrerequisite) {
                    searchBottomClearancePx().coerceAtMost(availableSize)
                } else 0f
                val visibleSize = availableSize - bottomClearance
                if (visibleSize < containerSize && size > visibleSize) return offset - clearance
                return defaultScrollSpec.calculateScrollDistance(offset - clearance, size, visibleSize)
            }
        }
    }
    val overscroll = rememberOverscrollEffect()
    val showMessage = LocalSettingsSearchMessage.current
    val unavailableMessage = stringResource(R.string.settings_target_unavailable)
    val historyPage = SearchHistoryStore.categoryPage(categoryId)
    val paused by rememberPreference(pauseSearchHistoryKey, false)
    val history = rememberSearchHistory(historyPage, paused)
    fun recordQuery(query: String = search.inputValue) {
        history.value = SearchHistoryStore.record(context.preferences, historyPage, query)
    }
    fun openInterfaceDestination(item: SettingsPageItem) {
        when (item) {
            SettingsGlassItem -> onSearchResultNavigate(SETTINGS_GLASS_ROUTE)
            SettingsThemeStoreItem -> navController.navigate(NavRoutes.themeStore.name)
            else -> item.route?.let { navController.navigate(it) }
        }
    }
    val cards = remember(categoryId) { cardsForCategory(categoryId) }
    val isSearching = search.inputValue.isNotBlank()
    val showInterfaceShortcuts = categoryId == "interface" && !isSearching
    val settingsHeaderItems = if (showInterfaceShortcuts) 2 else 1
    val profileShortcutIndex = if (categoryId == "system") rememberProfileShortcutSettingsIndex(context) else null
    val hasAudioPermission = if (categoryId == "data") rememberSettingsAudioPermission(context) else null
    val configuration = LocalConfiguration.current
    val countedLabels by produceState(emptyMap(), categoryId, context, configuration) {
        if (categoryId == "about") {
            value = withContext(NzikDispatchers.DATA) { aboutContributorSearchLabels(context) }
        }
    }
    val activeStorageProfileId = if (categoryId == "data") getActiveProfile(context) else null
    val entryMatches = searchSettingsEntries(context, search.inputValue, profileShortcutIndex, hasAudioPermission, countedLabels)
        .filter {
            it.destinationCategory(categoryId) == categoryId &&
                (activeStorageProfileId == null || it.availableForStorageProfile(storageSelection.value?.id, activeStorageProfileId))
        }
    val resetEntryScopes = entryMatches.filter { it.labelRes == R.string.settings_reset }.map { it.tab }.toSet()
    val matches = searchSettingsCardResults(context, search.inputValue).filter {
        it.categoryId() == categoryId && (it.titleRes != R.string.settings_reset || it.tab !in resetEntryScopes)
    }
    val interfacePageMatches = if (categoryId == "interface" && isSearching) {
        searchSettingsPageItems(context, search.inputValue).filter {
            it == SettingsGlassItem || it == SettingsThemeStoreItem || it.isThemeStoreCreatorPage()
        }
    } else emptyList()
    val exactInterfacePageMatches = interfacePageMatches.filter {
        normalizedSettingsText(context.getString(it.labelRes)) == normalizedSettingsText(search.inputValue)
    }
    val otherInterfacePageMatches = interfacePageMatches - exactInterfacePageMatches.toSet()
    val groupTitles = remember(cards) { cards.associate { it.titleRes to it.groupTitleRes } }
    val sourceTabs = remember(cards) { cards.map { it.tab }.distinct() }
    val slots = remember(categoryId) { sourceTabs.associateWith { SettingsCardSlots() } }
    val rows = if (isSearching) emptyList() else sourceTabs.flatMap { tab ->
        val selected = cards.filter { it.tab == tab && it.titleRes != R.string.settings_reset }.map { it.titleRes }.toSet()
        val titles = slots.getValue(tab).titles
        val ordered = if (titles.isEmpty()) {
            cards.filter { it.tab == tab && it.titleRes != R.string.settings_reset }.map { it.titleRes }
        } else titles.toList()
        ordered.filter { it in selected }.map { tab to it }
    }
    val latestRows by rememberUpdatedState(rows)
    val resetScopes = when {
        isSearching -> emptyList()
        categoryId == "downloads" -> listOf(DOWNLOAD_RESET_SCOPE)
        categoryId == "rewind" -> listOf(REWIND_RESET_SCOPE)
        categoryId == "system" -> cards.filter { it.titleRes == R.string.settings_reset }.map { it.tab } +
            listOf(DOWNLOAD_RESET_SCOPE, LISTEN_TOGETHER_RESET_SCOPE, PLAYBACK_RESET_SCOPE, PRIVACY_RESET_SCOPE, REWIND_RESET_SCOPE)
        else -> emptyList()
    }
    SettingsSearchEmptyFeedback(search.inputValue, matches.isEmpty() && entryMatches.isEmpty() && interfacePageMatches.isEmpty())
    LaunchedEffect(target, parentTarget, lifecycle) {
        if (target.isBlank() || searchTargetHandled || isSearching) return@LaunchedEffect
        if (categoryId == "privacy" && target in setOf(RewindMasterSettingsTarget, "card.9.rw_settings_master")) {
            val rewindMaster = AllSettingsEntryTargets.first { it.id == RewindMasterSettingsTarget }
            searchTargetHandled = true
            onSearchResultNavigate(rewindMaster.destinationRoute(context))
            return@LaunchedEffect
        }
        val storageRoute = target.split('|', limit = 3)
        val rawTarget = storageRoute.first()
        if (categoryId == "player" && rawTarget in setOf(
                InterfaceRoundnessSettingsTarget,
                ThumbnailRoundnessSettingsTarget,
                ArtistRoundnessSettingsTarget,
            )
        ) {
            val movedEntry = AllSettingsEntryTargets.first { it.id == rawTarget }
            searchTargetHandled = true
            onSearchResultNavigate(movedEntry.destinationRoute(context))
            return@LaunchedEffect
        }
        if (categoryId == "network") {
            val downloadTarget = when (rawTarget) {
                "network.network_status.download_quality_format",
                "embedded.network.download_quality_format" -> "embedded.network.download_quality_format"
                "card.6.settings_download_status",
                "card.6.settings_download_quality" -> "card.6.settings_download_quality"
                else -> null
            }
            if (downloadTarget != null) {
                searchTargetHandled = true
                onSearchResultNavigate("settingsCategory/downloads?target=${Uri.encode(downloadTarget)}")
                return@LaunchedEffect
            }
        }
        // Two layout frames include children and their initial conditional composition.
        withFrameNanos { }
        withFrameNanos { }
        val preferences = context.preferences
        val requiresExpandedPlayer = rawTarget in expandedArtworkTargets && !isLandscape &&
            preferences.getBoolean(showthumbnailKey, true) &&
            preferences.getEnum(playerTypeKey, PlayerType.Essential) == PlayerType.Modern &&
            !preferences.getBoolean(expandedplayerKey, false) &&
            !preferences.getBoolean(expandedplayertoggleKey, false) &&
            "expanded_player" !in readPlayerActionBarTopSlots(preferences)
        val requestedTarget = if (requiresExpandedPlayer) {
            "nested.appearance.player_action_bar.player_action_bar_buttons.1.expanded_player"
        } else when (rawTarget) {
            "appearance.player_presets_and_layout.icon_like_button" -> "appearance.timeline_and_controls.icon_like_button"
            "network.network_status.image_quality_format" -> "network.quality.image_quality_format"
            "network.network_status.audio_quality_format" -> "network.quality.audio_quality_format"
            "network.network_status.download_quality_format" -> "embedded.network.download_quality_format"
            "card.6.network_status" -> "card.6.quality"
            "card.6.settings_download_status" -> "card.6.settings_download_quality"
            "card.4.cache" -> settingsCardTargetId(context, 4, R.string.storage_breakdown_title)
            "card.4.auto_backup_title" -> "embedded.auto_backup.section"
            "card.7.on_device" -> "other.on_device.section"
            "ai.quick_picks.tips", "ai.quick_picks.quick_selection_type" -> {
                val prefs = context.preferences
                val showTips = prefs.getBoolean(showTipsKey, true)
                if (prefs.getBoolean(enableQuickPicksPageKey, true) && !showTips) {
                    SettingsNestedEntryTargets.firstOrNull {
                        it.nestedDestination?.openerId == "ai.quick_picks.quick_picks_content" &&
                            it.nestedDestination.itemId == "tips"
                    }?.id ?: rawTarget
                } else rawTarget
            }
            else -> rawTarget
        }
        val entry = findSettingsEntryTarget(context, requestedTarget)
        val storageEntry = entry?.cardTitleRes == R.string.storage_breakdown_title
        val profileStorageTarget = requestedTarget.startsWith("data.cache.") ||
            requestedTarget.startsWith("embedded.auto_backup.") || requestedTarget.startsWith("other.on_device.") ||
            storageRoute.size == 3
        if (storageEntry && profileStorageTarget) {
            val explicit = storageRoute.takeIf { it.size == 3 }?.let { ProfileStorageIdentity(it[2], it[1]) }
            registry.storageProfileTarget = withContext(NzikDispatchers.DATA) {
                if (explicit == null) profileStorageIdentity(context, getActiveProfile(context))
                else profileStorageIdentity(context, explicit.id)?.takeIf { it == explicit }
            }
            if (explicit != null && registry.storageProfileTarget == null) {
                searchTargetHandled = true
                showMessage(unavailableMessage)
                return@LaunchedEffect
            }
        }
        val storageCleanupTarget = storageEntry && isStorageCleanupSearchTarget(requestedTarget)
        if (storageEntry && profileStorageTarget && !storageCleanupTarget) {
            registry.storageEntryTarget = requestedTarget
        }
        val quickPicksCardId = settingsCardTargetId(context, 3, R.string.recommendations_title)
        val isQuickPicksContent = requestedTarget == quickPicksCardId ||
            (entry?.tab == 3 && entry.cardTitleRes == R.string.recommendations_title)
        val hiddenQuickPicksTarget = isQuickPicksContent && !context.preferences.getBoolean(enableQuickPicksPageKey, true)
        val originalCardId = entry?.let { settingsCardTargetId(context, it.tab, it.cardTitleRes) }
            ?: requestedTarget.takeIf { it.startsWith("card.") }
            ?: parentTarget
        val coverVisible = context.preferences.getBoolean(showthumbnailKey, true)
        val hiddenCoverLyricsTarget = categoryId == "player" && !coverVisible &&
            (requestedTarget == LyricsOnCoverSettingsTarget || requestedTarget == LyricsBackgroundSettingsTarget)
        val hiddenFullscreenLyricsTarget = categoryId == "player" && coverVisible &&
            originalCardId == settingsCardTargetId(context, 2, R.string.settings_section_fullscreen_lyrics_title) &&
            context.preferences.getBoolean(showlyricsthumbnailKey, true)
        val syncOverviewCard = settingsCardTargetId(context, 5, R.string.sync_data_with_ytm_account)
        val youtubeSyncTarget = categoryId == "youtube" && (requestedTarget.startsWith("accounts.autosync.") ||
            requestedTarget.startsWith("accounts.sync_import_from_youtube.") ||
            requestedTarget.startsWith("accounts.sync_push_to_youtube.") ||
            requestedTarget.startsWith("accounts.sync_data_with_ytm_account.") ||
            originalCardId in setOf(
                syncOverviewCard,
                settingsCardTargetId(context, 5, R.string.sync_imported_playlists_automatic_title),
                settingsCardTargetId(context, 5, R.string.sync_import_from_youtube),
                settingsCardTargetId(context, 5, R.string.sync_push_to_youtube),
            ))
        val youtubePrerequisite = when {
            youtubeSyncTarget ->
                youtubeSyncSearchPrerequisite(context, requestedTarget != YouTubeSyncMasterTarget && requestedTarget != syncOverviewCard)
            requestedTarget == YouTubeBrowseTarget || requestedTarget == YouTubeSearchTarget ->
                youtubeAccountSearchPrerequisite(context)
            else -> null
        }
        val coverBackgroundAllowsVisibility =
            preferences.getEnum(playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient) == PlayerBackgroundColors.BlurredCoverColor
        val cardId = when {
            hiddenQuickPicksTarget -> settingsCardTargetId(context, 3, R.string.settings_section_quick_picks_visibility_title)
            hiddenCoverLyricsTarget -> settingsCardTargetId(
                context, 2, if (coverBackgroundAllowsVisibility) R.string.settings_player_artwork_section_title
                else R.string.settings_player_background_section_title,
            )
            hiddenFullscreenLyricsTarget -> settingsCardTargetId(context, 2, R.string.lyrics_title)
            youtubePrerequisite != null -> settingsCardTargetId(
                context, 5, if (youtubePrerequisite.target == YouTubeSyncMasterTarget) R.string.sync_data_with_ytm_account
                else R.string.settings_youtube_music_title,
            )
            youtubeSyncTarget && latestRows.none { (tab, title) -> settingsCardTargetId(context, tab, title) == originalCardId } ->
                syncOverviewCard
            else -> originalCardId
        }
        val row = latestRows.indexOfFirst { (tab, title) ->
            settingsCardTargetId(context, tab, title) == cardId
        }
        val item = when {
            isSettingsResetDialogTarget(requestedTarget) || resetScopeForTarget(parentTarget) != null -> latestRows.size + settingsHeaderItems
            row >= 0 -> row + settingsHeaderItems
            else -> null
        }
        if (item != null) {
            // Lazy cards must be composed before exact-row availability can be evaluated.
            val paddingPx = with(density) { listPadding.calculateTopPadding().roundToPx() }
            scroll.scrollToItem(item, scrollOffset = paddingPx - searchClearancePx().roundToInt())
            withFrameNanos { }
            withFrameNanos { }
        }
        if (requestedTarget == SettingsResetChooserTarget || requestedTarget == SettingsResetAllTarget ||
            requestedTarget == SettingsResetGlassTarget || requestedTarget == SettingsResetDownloadsTarget ||
            requestedTarget == SettingsResetListenTogetherTarget || requestedTarget == SettingsResetPlaybackTarget ||
            requestedTarget == SettingsResetPrivacyTarget || requestedTarget == SettingsResetRewindTarget ||
            (requestedTarget.startsWith("card.") && resetScopeForTarget(requestedTarget)?.let(resetScopes::contains) == true)
        ) {
            searchTargetHandled = true
            return@LaunchedEffect
        }
        if (storageCleanupTarget) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                if (searchTargetHandled) return@repeatOnLifecycle
                registry.storageEntryTarget = requestedTarget
                try {
                    // Storage sampling also pauses outside RESUMED.
                    val requester = withTimeoutOrNull(STORAGE_CLEANUP_SEARCH_TIMEOUT_MS) {
                        snapshotFlow { registry.targets[requestedTarget] }.first { it != null }
                    }
                    searchTargetHandled = true
                    if (requester == null) {
                        showMessage(unavailableMessage)
                    } else {
                        withFrameNanos { }
                        requester.bringIntoView()
                        registry.blink(requestedTarget)
                    }
                } finally {
                    registry.storageEntryTarget = null
                }
            }
            return@LaunchedEffect
        }
        val nested = entry?.nestedDestination.takeUnless { hiddenQuickPicksTarget }
        if (requestedTarget == ListenTogetherCustomServerTarget &&
            registry.targets.containsKey("embedded.listen_together.listen_together_server_url")
        ) {
            registry.sheetTarget = requestedTarget
            withTimeoutOrNull(1500) {
                snapshotFlow { registry.targets[requestedTarget] }.first { it != null }
            }
        }
        if (storageEntry) {
            withTimeoutOrNull(1500) {
                snapshotFlow { registry.targets[requestedTarget] }.first { it != null }
            }
        }
        if (nested != null) {
            val opener = withTimeoutOrNull(1500) {
                snapshotFlow { registry.targets[nested.openerId] }.first { it != null }
            }
            if (opener != null) {
                registry.nestedTarget = entry
                settingsNestedDialog(nested.dialogId)?.showDialog()
                withTimeoutOrNull(1500) {
                    snapshotFlow { registry.targets[requestedTarget] }.first { it != null }
                }
            }
        }
        val disabledFontTarget = requestedTarget == "ui.settings_use_font_type.settings_use_font_type" &&
            preferences.getBoolean(useSystemFontKey, false)
        val unavailable = youtubePrerequisite != null || disabledFontTarget || hiddenFullscreenLyricsTarget ||
            hiddenCoverLyricsTarget || !registry.targets.containsKey(requestedTarget)
        if (unavailable && registry.sheetTarget == requestedTarget) registry.sheetTarget = null
        val needsQuickPicksForYou = requestedTarget != rawTarget &&
            rawTarget in setOf("ai.quick_picks.tips", "ai.quick_picks.quick_selection_type")
        val searchPrerequisite = when {
            unavailable -> when {
                youtubePrerequisite != null -> youtubePrerequisite
                entry?.paletteTitleRes != null -> SearchPrerequisite(
                    ThemeSettingsTarget, listOf(ColorPaletteName.Customized.textId),
                )
                hiddenQuickPicksTarget -> SearchPrerequisite("ai.tab_general.enable_quick_picks_page", listOf(R.string.common_state_on))
                hiddenCoverLyricsTarget -> if (coverBackgroundAllowsVisibility) {
                    SearchPrerequisite(ShowCoverSettingsTarget, listOf(R.string.common_state_on))
                } else {
                    SearchPrerequisite(BackgroundSettingsTarget, listOf(R.string.player_background_artwork_blurred_label))
                }
                requestedTarget == LyricsBackgroundSettingsTarget -> SearchPrerequisite(
                    LyricsOnCoverSettingsTarget, listOf(R.string.common_state_on),
                )
                hiddenFullscreenLyricsTarget -> SearchPrerequisite(
                    LyricsOnCoverSettingsTarget, listOf(R.string.common_state_off),
                )
                else -> settingsSearchPrerequisite(requestedTarget, preferences, registry.targets::containsKey) {
                    val profileId = registry.storageProfileTarget?.id ?: getActiveProfile(context)
                    context.isDeviceLibraryEnabled(profileId)
                }
                    ?: accountSearchPrerequisite(context, requestedTarget, registry.targets::containsKey)
                    ?: if (requestedTarget.startsWith("embedded.rewind.") &&
                        !DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true)
                    ) SearchPrerequisite(RewindMasterSettingsTarget, listOf(R.string.common_state_on)) else null
            }
            needsQuickPicksForYou || requiresExpandedPlayer ->
                SearchPrerequisite(requestedTarget, listOf(R.string.common_state_on))
            else -> null
        }
        if (unavailable || needsQuickPicksForYou || requiresExpandedPlayer) {
            if (unavailable && nested != null) {
                settingsNestedDialog(nested.dialogId)?.hideDialog()
                registry.nestedTarget = null
            }
            val requirement = searchPrerequisite?.let { prerequisite ->
                val labelRes = prerequisite.labelRes ?: AllSettingsEntryTargets.firstOrNull { it.id == prerequisite.target }?.labelRes
                labelRes?.let {
                    val label = context.getString(it)
                    val choices = (prerequisite.choices.map(context::getString) + prerequisite.literalChoices).joinToString(" / ")
                    if (choices.isEmpty()) label else "$label › $choices"
                }
            }
            val rewindParents = if (unavailable) unavailableRewindNotificationParents(requestedTarget) {
                DataStoreUtils.getBoolean(context, it, true)
            } else emptyList()
            showMessage(
                when {
                    rewindParents.isNotEmpty() -> context.getString(
                        R.string.settings_target_rewind_notification_prerequisite,
                        rewindParents.joinToString(" / ", transform = context::getString),
                    )
                    requirement != null -> context.getString(R.string.settings_target_prerequisite, requirement)
                    else -> unavailableMessage
                },
            )
        }
        val resolved = if (unavailable) {
            val prerequisite = searchPrerequisite?.target ?: when {
                entry?.paletteTitleRes != null -> ThemeSettingsTarget
                requestedTarget == RewindNotificationSectionTarget || requestedTarget == "embedded.rewind.section.alerts" ->
                    "embedded.rewind.section.summaries"
                requestedTarget.startsWith("embedded.rewind.") -> RewindMasterSettingsTarget
                hiddenFullscreenLyricsTarget || requestedTarget == LyricsBackgroundSettingsTarget -> LyricsOnCoverSettingsTarget
                requestedTarget.startsWith("other.on_device.") -> "other.on_device.enabled"
                youtubeSyncTarget -> YouTubeSyncMasterTarget
                else -> playerSettingsSearchFallback(requestedTarget, preferences, isLandscape)
                    ?: appearanceBehaviorSearchFallback(requestedTarget, registry.targets::containsKey)
            }
            if (prerequisite != null && prerequisite !in registry.targets) {
                val prerequisiteEntry = AllSettingsEntryTargets.firstOrNull { it.id == prerequisite }
                val prerequisiteRow = latestRows.indexOfFirst { (tab, title) ->
                    prerequisiteEntry != null && prerequisiteEntry.tab == tab && prerequisiteEntry.cardTitleRes == title
                }
                if (prerequisiteRow >= 0) {
                    val paddingPx = with(density) { listPadding.calculateTopPadding().roundToPx() }
                    scroll.scrollToItem(prerequisiteRow + settingsHeaderItems, scrollOffset = paddingPx - searchClearancePx().roundToInt())
                    withFrameNanos { }
                }
            }
            prerequisite?.takeIf(registry.targets::containsKey) ?: cardId
        } else requestedTarget
        withFrameNanos { }
        val requester = registry.targets[resolved]
        if (requester != null) {
            // A tall card is already positioned by the list. Bringing the full card into view
            // again can move its header behind the overlay to reveal more of its body.
            if (item == null || resolved != cardId) {
                targetingListRow = unavailable || (nested == null && registry.sheetTarget != requestedTarget)
                targetingLocalLibraryPrerequisite = unavailable && resolved == LocalMusicEnabledTarget
                try {
                    requester.bringIntoView()
                } finally {
                    targetingListRow = false
                    targetingLocalLibraryPrerequisite = false
                }
            }
        }
        // The destination stays on the back stack after a search hit. Restore its scroll and dialogs as-is.
        searchTargetHandled = true
        if (requester != null) registry.blink(resolved)
    }
    CompositionLocalProvider(
        LocalSettingsTargets provides registry,
        LocalSettingsStorageSelection provides storageSelection.takeIf { categoryId == "data" },
        LocalBringIntoViewSpec provides targetScrollSpec,
    ) {
        Box {
            Column(Modifier.glassFloatingActionContent(floatingBackdrop).testTag("settings.category.$categoryId").background(colorPalette().background0).fillMaxWidth().fillMaxHeight()) {
                // One source composition owns shared restart state and singleton dialogs.
                sourceTabs.forEach { tab ->
                    val selection = cards.filter { it.tab == tab }.map { it.titleRes }.toSet() - R.string.settings_reset
                    if (selection.isEmpty()) return@forEach
                    CompositionLocalProvider(
                        LocalSettingsCardSlots provides slots.getValue(tab),
                        LocalSettingsResetScope provides (SettingsCategories.firstOrNull { it.tab == tab }?.labelRes ?: R.string.settings_category_privacy),
                    ) {
                        SettingsSourceContent(
                            tab, contentSearch, navController, selection,
                            { title -> Modifier.settingsSearchTarget(settingsCardTargetId(context, tab, title)) },
                            searchTarget = target,
                        )
                    }
                }
                LazyColumn(
                    state = scroll,
                    contentPadding = listPadding,
                    overscrollEffect = if (scroll.canScrollForward || scroll.canScrollBackward) overscroll else null,
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("settings.category.list.$categoryId")
                        .then(if (captureFooterBackdrop) Modifier.layerBackdrop(footerBackdrop) else Modifier)
                        .onGloballyPositioned { listTopPx = it.positionInWindow().y },
                ) {
                    item(key = "header", contentType = "header") {
                        Column {
                            settingsSearchTitle(searchFocus, category.labelRes, category.iconRes)
                            settingsSearchDescription(searchFocus) {
                                SettingsPageDescription(stringResource(category.descriptionRes))
                            }
                            if (categoryId != "about") {
                                search.SearchBar(
                                    this,
                                    barPadding = searchFocus.barPadding,
                                    placeholderRes = R.string.settings_global_search_hint,
                                    onSearch = { recordQuery() },
                                )
                                SearchHistorySection(
                                    visible = search.isFocused && filterSettingsSearchHistory(history.value, search.inputValue).isNotEmpty(),
                                    queries = filterSettingsSearchHistory(history.value, search.inputValue),
                                    allQueries = history.value,
                                    onQueryClick = { search.input = TextFieldValue(it); recordQuery(it); search.isFocused = false },
                                    onQueryDelete = { history.value = SearchHistoryStore.delete(context.preferences, historyPage, it) },
                                    onQueryDeleteAll = { history.value = SearchHistoryStore.deleteAll(context.preferences, historyPage) },
                                )
                            }
                        }
                    }
                    if (showInterfaceShortcuts) {
                        item(key = "interface-shortcuts", contentType = "card") {
                            Column(Modifier.animateItem().settingsSearchContentVisibility(searchFocus.contentAlpha)) {
                                InterfaceSettingsShortcuts(::openInterfaceDestination)
                            }
                        }
                    }
                    items(exactInterfacePageMatches, key = { "page:${it.labelRes}" }, contentType = { "page" }) { item ->
                        SettingsResultCard(testTag = "settings.category.result.page.${item.route}", modifier = Modifier.animateItem()) {
                            GlobalPageItemRow(item, showSearchLocation = true, onItemSelected = {
                                recordQuery()
                                openInterfaceDestination(item)
                            })
                        }
                    }
                    items(entryMatches, key = { "entry:${it.id}" }, contentType = { "entry" }) { entry ->
                        SettingsEntryResultRow(
                            result = entry,
                            surfaceTag = "settings.category.result.entry.${entry.id}",
                            rowTag = "settings.category.entry.${entry.id}",
                            modifier = Modifier.animateItem(),
                            searchCategoryId = categoryId,
                            onClick = {
                                recordQuery()
                                onSearchResultNavigate(entry.destinationRoute(context, categoryId, storageSelection.value))
                            },
                        )
                    }
                    items(otherInterfacePageMatches, key = { "page:${it.labelRes}" }, contentType = { "page" }) { item ->
                        SettingsResultCard(testTag = "settings.category.result.page.${item.route}", modifier = Modifier.animateItem()) {
                            GlobalPageItemRow(item, showSearchLocation = true, onItemSelected = {
                                recordQuery()
                                openInterfaceDestination(item)
                            })
                        }
                    }
                    items(matches, key = { "result:${it.tab}:${it.titleRes}" }, contentType = { "card_result" }) { card ->
                        SettingsCardResultRow(
                            card = card,
                            surfaceTag = "settings.category.result.card.${card.tab}.${card.titleRes}",
                            modifier = Modifier.animateItem(),
                            rowTag = "settings.category.card.${card.tab}.${card.titleRes}",
                            onClick = {
                                recordQuery()
                                val cardTarget = Uri.encode(settingsCardTargetId(context, card.tab, card.titleRes))
                                onSearchResultNavigate("settingsCategory/${card.categoryId()}?target=$cardTarget")
                            },
                        )
                    }
                    items(rows, key = { (tab, title) -> "$tab:$title" }, contentType = { "card" }) { (tab, title) ->
                        CompositionLocalProvider(
                            LocalSettingsCardGroupTitle provides groupTitles[title],
                            LocalSettingsResetScope provides (SettingsCategories.firstOrNull { it.tab == tab }?.labelRes ?: R.string.settings_category_privacy),
                        ) {
                            Column(Modifier.animateItem().settingsSearchContentVisibility(searchFocus.contentAlpha)) {
                                slots.getValue(tab).content[title]?.value?.invoke()
                            }
                        }
                    }
                    if (resetScopes.isNotEmpty()) {
                        item(key = "reset", contentType = "reset") {
                            Column(Modifier.animateItem().settingsSearchContentVisibility(searchFocus.contentAlpha)) {
                                SettingsResetCard(
                                    resetScopes,
                                    target,
                                    onRestartRequired = requestPlayerRestart,
                                    allowAllSettings = categoryId == "system",
                                    dataResetAction = dataReset,
                                ) { tab ->
                                    CompositionLocalProvider(
                                        LocalSettingsCardSlots provides null,
                                        LocalSettingsResetScope provides SettingsCategories.first { it.tab == tab }.labelRes,
                                    ) {
                                        SettingsSourceContent(
                                            tab, contentSearch, navController, setOf(R.string.settings_reset),
                                            { title -> Modifier.settingsSearchTarget(settingsCardTargetId(context, tab, title)) },
                                            searchTarget = "",
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Box(Modifier.testTag("settings.category.footer").onSizeChanged {
                    pinnedFooterHeightPx = it.height
                    pageEntryId?.let { id -> reportFooterHeight(id, it.height) }
                }) {
                    SettingsPinnedFooter(
                        bottomSpacer = 0.dp,
                        contentPadding = footerPadding,
                        backdrop = footerBackdrop.takeIf { captureFooterBackdrop },
                        onVisibilityChanged = { hasPinnedFooter = it },
                    ) {
                        RestartPlayerService()
                    }
                }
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


@OptIn(ExperimentalAnimationApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SettingsSourceContent(
    tab: Int,
    search: Search,
    navController: NavController,
    selection: Set<Int>,
    decorate: @Composable (Int) -> Modifier,
    searchTarget: String,
) {
    when (tab) {
        0 -> GeneralSettingsContent(search, selectedCards = selection, cardModifier = decorate)
        1 -> UiSettingsContent(search, navController, selectedCards = selection, cardModifier = decorate)
        2 -> AppearanceSettingsContent(search, navController, selectedCards = selection, cardModifier = decorate)
        3 -> AIRecommendationSettingsContent(
            search, navController, selectedCards = selection, cardModifier = decorate,
        )
        4 -> DataSettingsContent(search, navController, selectedCards = selection, cardModifier = decorate)
        5 -> AccountsSettingsContent(search, navController, selectedCards = selection, cardModifier = decorate)
        6 -> NetworkSettingsContent(
            search, navController, selectedCards = selection, cardModifier = decorate, searchTarget = searchTarget,
        )
        7 -> OtherSettingsContent(search, selectedCards = selection, cardModifier = decorate)
        8 -> AboutSettingsContent(selectedCards = selection, cardModifier = decorate)
        9 -> {
            if (R.string.privacy_screen_protection in selection) SettingsCardSlot(R.string.privacy_screen_protection, modifier = { decorate(R.string.privacy_screen_protection) }) { PrivacyScreenCaptureCard() }
            if (R.string.permissions_usage_journal in selection) SettingsCardSlot(R.string.permissions_usage_journal, modifier = { decorate(R.string.permissions_usage_journal) }) { PermissionUsageSettingsCard() }
        }
    }
}
