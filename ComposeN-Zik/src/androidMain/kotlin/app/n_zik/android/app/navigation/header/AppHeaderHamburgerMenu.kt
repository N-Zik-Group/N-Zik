package app.n_zik.android.app.navigation.header

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.feature.maintenance.logs.dialog.CopyLogsDialog
import app.n_zik.android.feature.maintenance.logs.dialog.CrashLogDialog
import app.n_zik.android.feature.maintenance.logs.dialog.DebugLogDialog
import app.n_zik.android.feature.settings.dialog.navigation.BurgerMenuSettingsDialog
import app.n_zik.android.feature.integrations.components.ExtensionsSheet
import app.n_zik.android.design.glass.material.indicators.GlassHorizontalSeparator
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.feature.maintenance.components.MaintenanceSheet
import app.n_zik.android.design.menu.dropdown.DropdownMenu
import app.n_zik.android.design.menu.entries.menuToggleSemantics
import app.n_zik.android.design.menu.header.BurgerMenuItem
import app.n_zik.android.design.menu.header.DebugLogsMenuItem
import app.n_zik.android.design.menu.header.ExtensionsMenuItem
import app.n_zik.android.design.menu.header.MaintenanceMenuItem
import app.n_zik.android.design.menu.header.burgerMenuWidth
import app.n_zik.android.feature.rescue.screen.RescueActivity
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.core.network.offline.fullOfflineModeKey
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.integration.pip.isPipSupported
import app.n_zik.android.integration.pip.rememberPipHandler
import app.n_zik.android.app.shortcuts.ACTION_RESCUE
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.enablePictureInPictureKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberDataStoreBooleanPreference
import app.n_zik.android.data.settings.rememberPreference

@Composable
internal fun HamburgerMenu(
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
    // The persistent header must observe Rewind settings changes while it stays composed.
    val rewindEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_ENABLED, true)
    // Keep sheet state outside the menu, which is dismissed when either sheet opens.
    var showMaintenanceSheet by remember { mutableStateOf(false) }
    var showExtensionsSheet by remember { mutableStateOf(false) }

    val menuLabel = stringResource(R.string.common_menu_label)
    val openState = stringResource(R.string.accessibility_menu_open)
    val menu = DropdownMenu(
        expanded = expanded,
        trigger = trigger,
        // Apply alpha after surfaceColor, which returns opaque gray in pitch black.
        containerColor = surfaceColor(colorPalette().background0).copy(0.90f),
        onDismissRequest = onDismissRequest,
        modifier = Modifier.burgerMenuWidth().semantics {
            paneTitle = menuLabel
            stateDescription = openState
        },
    )
    val offlineMode by OfflineMode.rememberEnabled()

    // Read order and visibility together on each open so settings changes apply without a mid-menu update.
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
            // Reuse the monochrome launcher icon for the listening recap.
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
            // Keep the menu open so the user can toggle the mode again.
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
            // Every stored separator uses the same visibility toggle.
            "separator" -> menu.add { GlassHorizontalSeparator(area = GlassArea.Dropdowns) }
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
            "debug_logs" -> menu.add {
                DebugLogsMenuItem(
                    onLongClick = {
                        navController.navigate("${NavRoutes.settings.name}?tab=7&focus=debug")
                        onItemConsumed()
                    },
                    onConsume = onItemConsumed
                )
            }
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
    // Keep sheet hosts outside the menu popup and share one log dialog host across entry points.
    MaintenanceSheet(
        showSheet = showMaintenanceSheet,
        onDismissRequest = { showMaintenanceSheet = false },
        renderLogsDialog = false,
    )
    CopyLogsDialog.Render()
    ExtensionsSheet(
        showSheet = showExtensionsSheet,
        onDismissRequest = { showExtensionsSheet = false },
    )
    CrashLogDialog.Render()
    DebugLogDialog.Render()
}
