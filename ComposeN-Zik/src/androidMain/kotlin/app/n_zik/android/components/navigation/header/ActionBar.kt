package app.n_zik.android.components.navigation.header

import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.usesGlassMaterial
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import android.app.NotificationManager
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.n_zik.android.typography
import app.n_zik.android.components.ui.screens.notifications.InboxPreferences
import app.n_zik.android.components.ui.screens.notifications.InboxReadKey
import app.n_zik.android.components.ui.screens.notifications.inboxEntries
import app.n_zik.android.components.ui.screens.notifications.inboxIdentity
import kotlinx.coroutines.delay

import android.content.Intent
import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import app.n_zik.android.components.glass.GlassHorizontalSeparator
import androidx.compose.runtime.CompositionLocalProvider
import app.n_zik.android.components.glass.LocalGlassActionCellSize
import app.n_zik.android.uiRoundnessShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import app.n_zik.android.core.navigation.currentSearchShortcutRoute
import app.n_zik.android.R
import app.n_zik.android.artistThumbnailShape
import app.n_zik.android.components.dialog.logs.CopyLogsDialog
import app.n_zik.android.components.dialog.logs.CrashLogDialog
import app.n_zik.android.components.dialog.logs.DebugLogDialog
import app.n_zik.android.components.dialog.settings.BurgerMenuSettingsDialog
import app.n_zik.android.components.extensions.ExtensionsSheet
import app.n_zik.android.components.menu.header.BurgerMenuItem
import app.n_zik.android.components.menu.header.burgerMenuWidth
import app.n_zik.android.components.menu.header.DebugLogsMenuItem
import app.n_zik.android.components.menu.header.ExtensionsMenuItem
import app.n_zik.android.components.menu.header.MaintenanceMenuItem
import app.n_zik.android.components.maintenance.MaintenanceSheet
import app.n_zik.android.components.ui.screens.profiles.ProfileAvatarFrame
import app.n_zik.android.components.ui.screens.profiles.ProfileFaceAvatar
import app.n_zik.android.components.ui.screens.rescue.RescueActivity
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.components.settings.ui.visibleActions
import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.colorPalette
import app.n_zik.android.surfaceColor
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.core.navigation.shouldShowSearchShortcut
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.extensions.pip.isPipSupported
import app.n_zik.android.extensions.pip.rememberPipHandler
import app.n_zik.android.components.menu.DropdownMenu
import app.n_zik.android.components.menu.menuToggleSemantics
import app.n_zik.android.components.glass.GlassActionGroup
import app.n_zik.android.components.glass.usesGlassContour
import app.n_zik.android.components.glass.GlassVerticalActionGroup
import app.n_zik.android.components.glass.GlassActionGroupNativeItem
import app.n_zik.android.components.glass.GlassActionGroupItem
import app.n_zik.android.components.glass.GlassActionIconSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.res.painterResource
import app.n_zik.android.components.glass.GlassMenuTriggerState
import app.n_zik.android.components.glass.glassMenuTrigger
import app.n_zik.android.components.glass.glassAreaContour
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.ui.ToolbarGlyph
import app.n_zik.android.components.ui.toolbarInformation
import app.n_zik.android.utils.enablePictureInPictureKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.core.network.fullOfflineModeKey
import app.n_zik.android.shortcuts.ACTION_RESCUE
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.rememberDataStoreBooleanPreference
import kotlin.math.roundToInt

@Composable
private fun HamburgerMenu(
    expanded: Boolean,
    navController: NavController,
    onItemClick: (NavRoutes) -> Unit,
    onDismissRequest: () -> Unit,
    trigger: GlassMenuTriggerState?,
    onSearchClick: (() -> Unit)?,
    forcedShortcuts: Set<String>,
    onItemConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val enablePictureInPicture by rememberPreference(enablePictureInPictureKey, false)
    val pipHandler = rememberPipHandler()
    // Rewind master switch (spec GH-275): while off, the menu item below is hidden —
    // same conditional pattern as the PiP item.

    // Live preference read: this header stays composed across the whole session,
    // so a one-shot remember read would keep a stale value after a flip in the settings.
    val rewindEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_ENABLED, true)
    // Maintenance sheet (spec-maintenance-dialog): the state lives at the
    // HamburgerMenu body level (NOT inside the DropdownMenu content).

    // Opening the sheet calls onItemConsumed(), which dismisses the menu —
    // a remember inside the menu content could be destroyed on dismissal.

    // The header stays composed for the whole session.
    var showMaintenanceSheet by remember { mutableStateOf(false) }
    var showExtensionsSheet by remember { mutableStateOf(false) }

    val menuLabel = stringResource(R.string.common_menu_label)
    val openState = stringResource(R.string.accessibility_menu_open)
    val menu = DropdownMenu(
        expanded = expanded,
        trigger = trigger,
        // Alpha applied AFTER surfaceColor: wrapping the pre-alpha color would
        // drop the 0.90 in pitch black (surfaceColor returns an opaque gray)
        containerColor = surfaceColor(colorPalette().background0).copy(0.90f),
        onDismissRequest = onDismissRequest,
        modifier = Modifier.burgerMenuWidth().semantics {
            paneTitle = menuLabel
            stateDescription = openState
        },
    )
    // Customizable burger menu (spec-customizable-burger-menu): the stored order (parsed
    // defensively), the stored per-item toggles and the runtime conditions (rewind, offline
    // mode, PiP) intersect - a runtime condition always wins over a stored toggle. Legacy
    // items render through the shared BurgerMenuItem; the n_zik items keep their own
    // composables - only the rank/visibility changes.
    val offlineMode by OfflineMode.rememberEnabled()
    // Snapshot the stored order + toggles at each menu-open: the header stays composed
    // all session, and keying on `expanded` re-reads the store whenever the menu is
    // opened, so a reorder confirmed in the settings card applies on the next open
    // without a mid-open store read tearing the order/toggle pair.
    val burgerOrder = remember(expanded) {
        BurgerMenuSettingsDialog.parseOrder(DataStoreUtils.getString(context, DataStoreUtils.KEY_BURGER_MENU_ORDER))
    }
    val burgerToggles = remember(expanded) {
        BurgerMenuSettingsDialog.allItemIds.associateWith { id ->
            DataStoreUtils.getBoolean(
                context, DataStoreUtils.burgerMenuToggleKey(id), DataStoreUtils.burgerMenuDefaultVisibility(id),
            )
        }
    }
    // Every legacy item is rendered through the shared BurgerMenuItem (short tap = the
    // feature, long press = deep link to the item's settings card); the three n_zik items
    // below keep their own composables.
    BurgerMenuSettingsDialog.resolveVisibleIds(burgerOrder, burgerToggles, forcedShortcuts).forEach { id ->
        when (id) {
            "search" -> if (onSearchClick != null) {
                menu.add(DropdownMenu.Item(
                    iconId = R.drawable.search,
                    textId = R.string.search_title,
                    onClick = onSearchClick,
                ))
            }
            "notifications" -> menu.add(DropdownMenu.Item(
                iconId = R.drawable.notification2,
                textId = R.string.notification_inbox_title,
                onClick = { onItemClick(NavRoutes.notifications) },
            ))
            // History button
            "history" -> menu.add {
                BurgerMenuItem(
                    iconRes = R.drawable.history,
                    label = stringResource(R.string.library_history_title),
                    onShortTap = { onItemClick(NavRoutes.history) },
                    onLongTap = {
                        navController.navigate("${NavRoutes.settings.name}?tab=4&focus=history")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
            // Statistics button
            "statistics" -> menu.add {
                BurgerMenuItem(
                    iconRes = R.drawable.stats_chart,
                    label = stringResource(R.string.statistics_title),
                    onShortTap = { onItemClick(NavRoutes.statistics) },
                    onLongTap = {
                        navController.navigate("${NavRoutes.settings.name}?tab=3&focus=statistics")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
            // Rewind button (Cubic-style yearly listening recap, issue #275); hidden
            // while the feature is disabled in the settings (spec GH-275).
            // Uses the monochrome logo (ic_launcher_monochrome - the black & white one
            // the player's media notification uses) instead of a generic icon.
            "rewind" -> if (rewindEnabled)
                menu.add {
                    BurgerMenuItem(
                        iconRes = R.drawable.ic_launcher_monochrome,
                        label = stringResource(R.string.rewind_title),
                        onShortTap = { onItemClick(NavRoutes.rewindHome) },
                        onLongTap = {
                            navController.navigate("${NavRoutes.settings.name}?tab=3&focus=rewind")
                            onItemConsumed()
                        },
                        onConsume = onItemConsumed
                    )
                }
            // Full offline mode toggle (spec-full-offline-mode): per-profile persistent flag
            // feeding the effective online predicate. The menu stays open (no
            // onItemConsumed) so the user can re-toggle and watch the surrounding state react.
            // The label mirrors the live state, like the debug-logs entry.
            "offline_mode" -> menu.add {
                BurgerMenuItem(
                    iconRes = R.drawable.airplane,
                    label = stringResource(if (offlineMode) R.string.network_action_disable_offline_mode else R.string.network_action_enable_offline_mode),
                    modifier = Modifier.menuToggleSemantics(offlineMode),
                    onShortTap = { context.preferences.edit().putBoolean(fullOfflineModeKey, !offlineMode).apply() },
                    onLongTap = {
                        navController.navigate("${NavRoutes.settings.name}?tab=6&focus=offline")
                        onItemConsumed()
                    }
                )
            }
            // Listen Together button (spec-listen-together) - removed while full offline
            // mode is on (audit hole #2: the WS client stays ungated, only the entry is
            // closed at UX level; the reconnection monitor goes mode-aware via the predicate)
            "listen_together" -> if (!offlineMode)
                menu.add {
                    BurgerMenuItem(
                        iconRes = R.drawable.people,
                        label = stringResource(R.string.listen_together_title),
                        onShortTap = { onItemClick(NavRoutes.listenTogether) },
                        onLongTap = {
                            navController.navigate("${NavRoutes.settings.name}?tab=5&focus=listentogether")
                            onItemConsumed()
                        },
                        onConsume = onItemConsumed
                    )
                }
            // PC server button
            "bridge_server" -> menu.add {
                BurgerMenuItem(
                    iconRes = R.drawable.devices,
                    label = stringResource(R.string.bridge_server),
                    onShortTap = { onItemClick(NavRoutes.bridgeServer) },
                    onLongTap = {
                        navController.navigate("${NavRoutes.settings.name}?tab=6&focus=pcserver")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
            // Profiles button
            "profiles" -> menu.add {
                BurgerMenuItem(
                    iconRes = R.drawable.person,
                    label = stringResource(R.string.profile_title),
                    onShortTap = { onItemClick(NavRoutes.profiles) },
                    onLongTap = {
                        navController.navigate("${NavRoutes.settings.name}?tab=5&focus=profiles")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
            // Picture in picture button
            "pip" -> if (isPipSupported && enablePictureInPicture)
                menu.add {
                    BurgerMenuItem(
                        iconRes = R.drawable.images_sharp,
                        label = stringResource(R.string.navigation_action_picture_in_picture),
                        onShortTap = {
                            if (pipHandler.enterPictureInPictureMode()) {
                                onItemConsumed()
                            } else {
                                Toaster.e(R.string.settings_picture_in_picture_open_failed)
                            }
                        },
                        onLongTap = {
                            navController.navigate("${NavRoutes.settings.name}?tab=0&focus=pip")
                            onItemConsumed()
                        }
                    )
                }
            // Separator (G5 renegotiated): each stored instance renders one divider; all
            // instances share the single customizer toggle (off hides every one)
            "separator" -> menu.add { GlassHorizontalSeparator(area = GlassArea.Dropdowns) }
            // Settings button
            "settings" -> menu.add {
                BurgerMenuItem(
                    iconRes = R.drawable.settings,
                    label = stringResource(R.string.settings_title),
                    onShortTap = { onItemClick(NavRoutes.settings) },
                    onLongTap = {
                        navController.navigate("${NavRoutes.settings.name}?tab=1&focus=burger")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
            // Extensions button (spec-ffmpeg-extension-module): short tap opens the
            // Extensions sheet (module state + actions), long press opens the Misc
            // settings directly on the Extensions card - same pattern as Maintenance
            "extensions" -> menu.add {
                ExtensionsMenuItem(
                    onOpen = { showExtensionsSheet = true },
                    onLongClick = {
                        navController.navigate("${NavRoutes.settings.name}?tab=7&focus=extensions")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
            // Debug button (same design as the other items: short tap toggles the debug logs,
            // long press opens the Misc settings directly on the Debug card)
            "debug_logs" -> menu.add {
                DebugLogsMenuItem(
                    onLongClick = {
                        navController.navigate("${NavRoutes.settings.name}?tab=7&focus=debug")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
            // Maintenance button (spec-maintenance-dialog): short tap opens the app-state
            // sheet, long press opens the Misc settings directly on the Maintenance card
            "maintenance" -> menu.add {
                MaintenanceMenuItem(
                    onOpen = { showMaintenanceSheet = true },
                    onLongClick = {
                        navController.navigate("${NavRoutes.settings.name}?tab=7&focus=maintenance")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
            // Rescue Center button (opens the :rescue process activity, same intent as the launcher shortcut)
            "rescue_center" -> menu.add {
                BurgerMenuItem(
                    iconRes = R.drawable.shortcut_rescue,
                    label = stringResource(R.string.recovery_center),
                    onShortTap = {
                        context.startActivity(
                            Intent(context, RescueActivity::class.java).setAction(ACTION_RESCUE)
                        )
                    },
                    onLongTap = {
                        navController.navigate("${NavRoutes.settings.name}?tab=7&focus=rescue")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
        }
    }
    menu.Draw()
    // Maintenance sheet (spec-maintenance-dialog): composed as a SIBLING of the
    // Popup (never inside the menu content), driven by the body-level state above.

    // renderLogsDialog = false: the single CopyLogsDialog.Render() host for the
    // whole app lives just below.

    // This header stays composed for the entire session (the AppNavigation topBar),
    // so it is alive on every screen.
    //
    // Both sheet entry points (burger + Misc settings card) share it.

    // Render() is a singleton: a second Render() would stack a second dialog
    // on top of the first.
    MaintenanceSheet(
        showSheet = showMaintenanceSheet,
        onDismissRequest = { showMaintenanceSheet = false },
        renderLogsDialog = false,
    )
    CopyLogsDialog.Render()
    // Extensions sheet (spec-ffmpeg-extension-module): same sibling-of-the-Popup
    // pattern as the Maintenance sheet above - this persistent header hosts it
    // for the whole app.
    ExtensionsSheet(
        showSheet = showExtensionsSheet,
        onDismissRequest = { showExtensionsSheet = false },
    )
    // Crash + debug log dialog hosts (spec-maintenance-dialog): same singleton-host
    // rule as CopyLogsDialog above.

    // This persistent header is the single Render() host for the whole app,
    // so both sheet entry points share it.
    CrashLogDialog.Render()
    DebugLogDialog.Render()
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun ActionBar(
    navController: NavController,
    vertical: Boolean = false,
) {
    val routeEntry by navController.currentBackStackEntryAsState()
    var expanded by remember(routeEntry?.id) { mutableStateOf(false) }
    val menuTrigger = rememberHeaderMenuTrigger(vertical)
    val menuLabel = stringResource(R.string.common_menu_label)
    val profileLabel = stringResource(R.string.profile_title)
    val menuStateLabel = stringResource(
        if (expanded) R.string.accessibility_menu_open else R.string.accessibility_menu_closed,
    )
    val profileMenuSemantics = Modifier.semantics {
        contentDescription = menuLabel
        stateDescription = menuStateLabel
    }

    val activeFace = LocalHeaderProfileFace.current ?: rememberHeaderProfileFace()

    val glass = rememberGlassSettings()
    val useGlass = glass.usesGlassMaterial(GlassArea.Header)
    val actions = ToolbarSurface.HEADER.visibleActions()
    val currentRoute = currentSearchShortcutRoute(navController)
    val showHeaderSearch = shouldShowSearchShortcut(currentRoute)
    val sideSearchProgress = LocalSideHeaderSearchProgress.current ?: headerSearchJoinProgress(showHeaderSearch)
    val occupiedActions = actions.filter { it != ToolbarAction.SEARCH || sideSearchProgress.value > 0f }
    val profileIndex = occupiedActions.indexOf(ToolbarAction.PROFILE_MENU)
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var unread by remember { mutableStateOf(0) }
    val isPreview = LocalThemePreview.current != null
    val showNotifications = ToolbarAction.NOTIFICATIONS in actions
    LaunchedEffect(context, lifecycle, isPreview, showNotifications) {
        if (!isPreview && showNotifications) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val preferences = context.getSharedPreferences(InboxPreferences, 0)
            while (true) {
                val read = preferences.getStringSet(InboxReadKey, emptySet()).orEmpty()
                unread = manager.activeNotifications.toList().inboxEntries().count { it.inboxIdentity() !in read }
                delay(1_000)
            }
        }
    }
    val openNotifications: () -> Unit = {
        navController.navigate(NavRoutes.notifications.name) { launchSingleTop = true }
    }
    val notificationLabel = stringResource(R.string.notification_inbox_title)
    val searchLabel = stringResource(R.string.search_title)
    val notificationInformation = toolbarInformation(notificationLabel)
    val searchInformation = toolbarInformation(searchLabel)
    val profileInformation = toolbarInformation(profileLabel)
    val notificationIcon: @Composable () -> Unit = {
        val palette = colorPalette()
        val iconSize = if (useGlass) GlassActionIconSize else HeaderNativeActionIconSize
        Box(Modifier.size(HeaderActionCanvasSize), contentAlignment = Alignment.Center) {
            ToolbarGlyph(painterResource(R.drawable.notification2), notificationLabel,
                modifier = Modifier.size(iconSize), tint = LocalContentColor.current)
            if (unread > 0) {
                val label = stringResource(R.string.notification_inbox_unread, unread)
                BasicText(
                    text = if (unread > 99) "99+" else unread.toString(),
                    modifier = Modifier.align(Alignment.TopEnd)
                        .offset(x = (-5).dp, y = 5.dp)
                        .zIndex(1f)
                        .defaultMinSize(minWidth = 14.dp)
                        .background(palette.accent, CircleShape)
                        .padding(horizontal = 3.dp)
                        .semantics { contentDescription = label },
                    style = typography().xxs.copy(color = palette.onAccent, textAlign = TextAlign.Center),
                )
            }
        }
    }
    val profileContent: @Composable () -> Unit = {
        val face = activeFace
        ProfileAvatarFrame(size = 28.dp, area = GlassArea.Header, settings = glass) {
            ProfileFaceAvatar(
                avatar = face.avatar, faceName = face.name, size = 28.dp,
                modifier = Modifier.clip(artistThumbnailShape()).clearAndSetSemantics { },
            )
        }
    }
    val openSearch: () -> Unit = {
        if (shouldShowSearchShortcut(navController.currentDestination?.route)) {
            navController.navigate(NavRoutes.search.name) { launchSingleTop = true }
        }
    }
    val renderActions: @Composable () -> Unit = {
        actions.forEach { action ->
            key(action) {
                val index = occupiedActions.indexOf(action)
                when (action) {
                    ToolbarAction.NOTIFICATIONS -> if (vertical || useGlass) {
                        GlassActionGroupItem(
                            onClick = openNotifications,
                            onLongClick = notificationInformation,
                            onLongClickLabel = notificationLabel,
                            groupIndex = index.takeUnless { vertical },
                            nativeIndication = !useGlass,
                        ) { notificationIcon() }
                    } else {
                        GlassActionGroupNativeItem(index) {
                            GlassActionGroupItem(
                                onClick = openNotifications,
                                onLongClick = notificationInformation,
                                onLongClickLabel = notificationLabel,
                                nativeIndication = true,
                            ) { notificationIcon() }
                        }
                    }
                    ToolbarAction.SEARCH -> {
                        val searchContent: @Composable () -> Unit = {
                            if (vertical || useGlass) {
                                GlassActionGroupItem(
                                    onClick = openSearch,
                                    onLongClick = searchInformation,
                                    onLongClickLabel = searchLabel,
                                    groupIndex = index.takeIf { !vertical && it >= 0 },
                                    enabled = showHeaderSearch,
                                    nativeIndication = !useGlass,
                                ) {
                                    ToolbarGlyph(
                                        painterResource(R.drawable.search),
                                        searchLabel,
                                        modifier = Modifier.size(GlassActionIconSize),
                                        tint = LocalContentColor.current,
                                    )
                                }
                            } else {
                                GlassActionGroupNativeItem(index.coerceAtLeast(0)) {
                                    val shape = uiRoundnessShape()
                                    GlassActionGroupItem(
                                        onClick = openSearch,
                                        modifier = Modifier.glassAreaContour(glass, GlassArea.Header, shape),
                                        enabled = showHeaderSearch,
                                        nativeIndication = true,
                                        onLongClick = searchInformation,
                                        onLongClickLabel = searchLabel,
                                        shape = shape,
                                    ) {
                                        ToolbarGlyph(
                                            painterResource(R.drawable.search),
                                            searchLabel,
                                            modifier = Modifier.size(HeaderNativeActionIconSize),
                                            tint = LocalContentColor.current,
                                        )
                                    }
                                }
                            }
                        }
                        if (vertical) VerticalHeaderSearchVisibility(sideSearchProgress, fade = !useGlass, content = searchContent)
                        else HorizontalHeaderSearchVisibility(sideSearchProgress, fade = !useGlass, content = searchContent)
                    }
                    ToolbarAction.PROFILE_MENU -> if (vertical || useGlass) {
                        GlassActionGroupItem(
                            onClick = { expanded = !expanded },
                            onLongClick = profileInformation,
                            onLongClickLabel = profileLabel,
                            modifier = profileMenuSemantics,
                            menuTrigger = menuTrigger,
                            groupIndex = index.takeUnless { vertical },
                            nativeIndication = !useGlass,
                        ) { profileContent() }
                    } else {
                        GlassActionGroupNativeItem(index) {
                            val sourceShape = uiRoundnessShape()
                            SideEffect {
                                menuTrigger.content = profileContent
                                menuTrigger.shape = sourceShape
                            }
                            Box(
                                modifier = Modifier.size(HeaderActionCanvasSize).glassMenuTrigger(menuTrigger)
                                    .clip(sourceShape)
                                    .then(profileMenuSemantics)
                                    .combinedClickable(
                                        role = Role.Button,
                                        onClick = { expanded = !expanded },
                                        onLongClick = profileInformation,
                                        onLongClickLabel = profileLabel,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) { profileContent() }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
    CompositionLocalProvider(LocalGlassActionCellSize provides HeaderActionCellSize) {
        if (vertical) {
            val cellHeight = with(LocalDensity.current) { HeaderActionCellSize.height.roundToPx() }
            val profileTop = actions.takeWhile { it != ToolbarAction.PROFILE_MENU }.sumOf { action ->
                if (action == ToolbarAction.SEARCH) (cellHeight * sideSearchProgress.value).roundToInt() else cellHeight
            }
            GlassVerticalActionGroup(
                glass,
                GlassArea.Header,
                trailingTrigger = menuTrigger,
                actionCount = occupiedActions.size,
                triggerOffsetPx = profileTop,
            ) { renderActions() }
        } else {
            GlassActionGroup(
                glass,
                GlassArea.Header,
                trailingTrigger = menuTrigger,
                menuActionCount = occupiedActions.size,
                menuTriggerIndex = profileIndex,
                drawSurface = useGlass || glass.usesGlassContour(GlassArea.Header),
                separatorBefore = if (profileIndex > 0) setOf(profileIndex) else emptySet(),
                detachRemainingActionsOnMenu = true,
                filmColor = if (useGlass) surfaceColor(colorPalette().background1) else null,
            ) { renderActions() }
        }
    }
    Box(modifier = Modifier, contentAlignment = Alignment.Center) {
        val onItemClick: (NavRoutes) -> Unit = {
            expanded = false
            navController.navigate(it.name) { launchSingleTop = true }
        }
        val onDismissRequest: () -> Unit = { expanded = false }
        HamburgerMenu(
            expanded = expanded,
            navController = navController,
            onItemClick = onItemClick,
            onDismissRequest = onDismissRequest,
            trigger = menuTrigger,
            onSearchClick = if (showHeaderSearch) {
                {
                    onDismissRequest()
                    openSearch()
                }
            } else null,
            forcedShortcuts = BurgerMenuSettingsDialog.forcedShortcuts(actions),
            onItemConsumed = { expanded = false }
        )
    }
}





