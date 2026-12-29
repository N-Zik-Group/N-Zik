package app.n_zik.android.app.navigation.header

import kotlin.math.roundToInt
import android.app.NotificationManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.delay
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.navigation.BurgerMenuSettingsDialog
import app.n_zik.android.design.glass.actions.GlassActionGroup
import app.n_zik.android.design.glass.actions.GlassActionGroupItem
import app.n_zik.android.design.glass.actions.GlassActionGroupNativeItem
import app.n_zik.android.design.glass.actions.GlassActionIconSize
import app.n_zik.android.design.glass.actions.GlassVerticalActionGroup
import app.n_zik.android.design.glass.actions.LocalGlassActionCellSize
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.menu.glassMenuTrigger
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.feature.notifications.screen.InboxPreferences
import app.n_zik.android.feature.notifications.screen.InboxReadKey
import app.n_zik.android.feature.notifications.screen.inboxEntries
import app.n_zik.android.feature.notifications.screen.inboxIdentity
import app.n_zik.android.feature.profiles.screen.ProfileAvatarFrame
import app.n_zik.android.feature.profiles.screen.ProfileFaceAvatar
import app.n_zik.android.design.toolbar.ToolbarGlyph
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.app.navigation.policy.currentSearchShortcutRoute
import app.n_zik.android.app.navigation.policy.shouldShowSearchShortcut
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState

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
    val unread by rememberUnreadCount(ToolbarAction.NOTIFICATIONS in actions)
    val openNotifications: () -> Unit = {
        navController.navigate(NavRoutes.notifications.name) { launchSingleTop = true }
    }
    val notificationLabel = stringResource(R.string.notification_inbox_title)
    val searchLabel = stringResource(R.string.search_title)
    val profileInformation = toolbarInformation(profileLabel)
    val notificationIcon: @Composable () -> Unit = {
        NotificationBadge(useGlass, notificationLabel, unread)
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
                    ToolbarAction.NOTIFICATIONS -> HeaderNotification(
                        vertical, useGlass, index, openNotifications, notificationLabel, notificationIcon,
                    )
                    ToolbarAction.SEARCH -> {
                        HeaderSearch(
                            vertical, glass, sideSearchProgress, index, showHeaderSearch, openSearch, searchLabel,
                        )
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
    HeaderActionGroup(
        vertical, glass, actions, occupiedActions, sideSearchProgress, menuTrigger, renderActions,
    )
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

@Composable
private fun rememberUnreadCount(showNotifications: Boolean): State<Int> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val unread = remember { mutableStateOf(0) }
    val isPreview = LocalThemePreview.current != null
    LaunchedEffect(context, lifecycle, isPreview, showNotifications) {
        if (!isPreview && showNotifications) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val preferences = context.getSharedPreferences(InboxPreferences, 0)
            while (true) {
                val read = preferences.getStringSet(InboxReadKey, emptySet()).orEmpty()
                unread.value = manager.activeNotifications.toList().inboxEntries().count { it.inboxIdentity() !in read }
                delay(1_000)
            }
        }
    }
    return unread
}

@Composable
private fun NotificationBadge(useGlass: Boolean, notificationLabel: String, unread: Int) {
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

@Composable
private fun HeaderSearch(
    vertical: Boolean,
    glass: GlassSettings,
    sideSearchProgress: State<Float>,
    index: Int,
    showHeaderSearch: Boolean,
    openSearch: () -> Unit,
    searchLabel: String,
) {
    val useGlass = glass.usesGlassMaterial(GlassArea.Header)
    val searchInformation = toolbarInformation(searchLabel)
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

@Composable
private fun HeaderNotification(
    vertical: Boolean,
    useGlass: Boolean,
    index: Int,
    openNotifications: () -> Unit,
    notificationLabel: String,
    notificationIcon: @Composable () -> Unit,
) {
    val notificationInformation = toolbarInformation(notificationLabel)
    if (vertical || useGlass) {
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
}

@Composable
private fun HeaderActionGroup(
    vertical: Boolean,
    glass: GlassSettings,
    actions: List<ToolbarAction>,
    occupiedActions: List<ToolbarAction>,
    sideSearchProgress: State<Float>,
    menuTrigger: GlassMenuTriggerState,
    renderActions: @Composable () -> Unit,
) {
    val useGlass = glass.usesGlassMaterial(GlassArea.Header)
    val profileIndex = occupiedActions.indexOf(ToolbarAction.PROFILE_MENU)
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
}
