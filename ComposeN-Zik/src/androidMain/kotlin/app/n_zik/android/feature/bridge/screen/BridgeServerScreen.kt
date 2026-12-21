package app.n_zik.android.feature.bridge.screen

import java.util.Locale
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.core.privacy.PermissionFeature

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import app.n_zik.android.design.glass.controls.PageButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageTitle
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageDescription
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.integration.bridge.state.BridgeState
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal const val BridgePairedDevicesSettingsTarget = "network.bridge_server.paired_devices"

internal enum class BridgeSettingsSection(val itemKey: String) {
    AutoStop("autoStop"),
    PairedDevices("devices");

    companion object {
        fun forTarget(id: String): BridgeSettingsSection? = when {
            id == BridgePairedDevicesSettingsTarget -> PairedDevices
            BridgeAutoStopTarget.entries.any { it.id == id } -> AutoStop
            else -> null
        }
    }
}

/** Manages the PC bridge, pairing and connected devices. */
@Composable
fun BridgeServerScreen(
    navController: NavController,
    miniPlayer: @Composable () -> Unit = {},
    settingsTarget: String = "",
) {
    val context = LocalContext.current
    val state by BridgeServerController.state.collectAsStateWithLifecycle()
    val pairingCode by BridgeServerController.pairingCode.collectAsStateWithLifecycle()
    val activeDevice by BridgeServerController.activeDevice.collectAsStateWithLifecycle()
    val autoStopSettings by BridgeServerController.loadedAutoStopSettings
        .collectAsStateWithLifecycle(initialValue = BridgeServerController.currentLoadedAutoStopSettings)
    val pairedDevices by BridgeServerController.loadedPairedDevices
        .collectAsStateWithLifecycle(
            initialValue = BridgeServerController.currentPairedDevices,
            context = NzikDispatchers.DATA,
        )
    val listState = rememberLazyListState()
    val targetRegistry = remember { SettingsTargetRegistry() }
    val targetSection = BridgeSettingsSection.forTarget(settingsTarget)
    val running = state as? BridgeState.Running
    val connected = activeDevice.takeIf { running != null }
    val firstSettingsSectionIndex = 3 + (if (connected != null) 1 else 0) + (if (running != null) 1 else 0)
    var targetHandled by rememberSaveable(settingsTarget) { mutableStateOf(false) }
    LaunchedEffect(settingsTarget, firstSettingsSectionIndex) {
        if (targetSection == null || targetHandled) return@LaunchedEffect
        listState.scrollToItem(firstSettingsSectionIndex + targetSection.ordinal)
        val requester = withTimeoutOrNull(1500) {
            snapshotFlow { targetRegistry.targets[settingsTarget] }.first { it != null }
        } ?: return@LaunchedEffect
        requester.bringIntoView()
        targetHandled = true
        targetRegistry.blink(settingsTarget)
    }
    LaunchedEffect(Unit) { BridgeServerController.loadDeviceStore(context) }
    LaunchedEffect(Unit) { BridgeServerController.loadAutoStopSettings(context) }
    LaunchedEffect(Unit) {
        BridgeServerController.pairedEvents.collect { deviceName ->
            Toaster.s(R.string.bridge_pair_success, deviceName)
        }
    }
    // Leaving the page leaves pairing mode: no code stays active (contract §4.1)
    DisposableEffect(Unit) {
        onDispose { BridgeServerController.closePairing() }
    }
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    // Local network permission is asked at Start time only, never at app launch
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        PermissionUsageJournal.result(context, PermissionFeature.PC_SERVER, "android.permission.ACCESS_LOCAL_NETWORK", granted)
        permissionDenied = !granted
        if (granted) BridgeServerController.start(context)
    }
    val onStart: () -> Unit = {
        val missing = BridgeServerController.missingPermission(context)
        if (missing != null) {
            PermissionUsageJournal.request(context, PermissionFeature.PC_SERVER, missing)
            permissionLauncher.launch(missing)
        } else {
            permissionDenied = false
            BridgeServerController.start(context)
        }
    }

    // Single nav item: no navigation bar is drawn, reserve only the mini-player room
    // (same computation as the Listen Together screen)
    val isFloatingNav = NavigationBarPosition.BottomFloating.isCurrent()
    val miniPlayerRoom = Dimensions.navBarBottomPadding(isFloatingNav) + if (isFloatingNav) 10.dp else 15.dp
    val bottomContentSpacer =
        if (LocalPlayerServiceBinder.current?.player?.currentMediaItem != null) {
            Dimensions.miniPlayerHeight + miniPlayerRoom
        } else {
            miniPlayerRoom
        }

    Skeleton(
        navController = navController,
        topInsetHandledByContent = true,
        miniPlayer = miniPlayer,
        navBarContent = { item ->
            item(0, stringResource(R.string.bridge_server), R.drawable.devices)
        },
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = bottomContentSpacer)),
            ) {
                item(key = "header", contentType = "header") {
                    SettingsPageTitle(stringResource(R.string.bridge_server), R.drawable.devices)
                    SettingsPageDescription(stringResource(R.string.bridge_server_description))
                }
                if (connected != null) {
                    item(key = "connected", contentType = "card") {
                        ConnectedPcCard(connected)
                    }
                }
                item(key = "status", contentType = "card") {
                    BridgeStatusCard(
                        state = state,
                        permissionDenied = permissionDenied,
                        onStart = onStart,
                        onStop = { BridgeServerController.stop(context) },
                    )
                }
                item(key = "battery", contentType = "card") {
                    BatteryOptimizationWarning()
                }
                if (running != null) {
                    item(key = "pair", contentType = "card") {
                        PairPcCard(running = running, code = pairingCode)
                    }
                }
                item(key = BridgeSettingsSection.AutoStop.itemKey, contentType = "card") {
                    CompositionLocalProvider(LocalSettingsTargets provides targetRegistry.takeIf { targetSection == BridgeSettingsSection.AutoStop }) {
                        AutoStopCard(autoStopSettings)
                    }
                }
                item(key = BridgeSettingsSection.PairedDevices.itemKey, contentType = "card") {
                    CompositionLocalProvider(LocalSettingsTargets provides targetRegistry.takeIf { targetSection == BridgeSettingsSection.PairedDevices }) {
                        PairedDevicesCard(pairedDevices)
                    }
                }
            }
        }
    }
}

@Composable
private fun BridgeStatusCard(
    state: BridgeState,
    permissionDenied: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val palette = colorPalette()
    val (label, color) = when (state) {
        is BridgeState.Running -> stringResource(R.string.bridge_server_state_running) to palette.accent
        BridgeState.Starting -> stringResource(R.string.bridge_server_starting) to palette.accent.copy(alpha = 0.6f)
        BridgeState.Stopping -> stringResource(R.string.bridge_server_state_stopping) to palette.accent.copy(alpha = 0.6f)
        BridgeState.NotOnWifi -> stringResource(R.string.bridge_server_stopped_wifi) to palette.red
        BridgeState.Failed -> stringResource(R.string.bridge_server_failed) to palette.red
        BridgeState.Stopped -> stringResource(R.string.bridge_server_stopped) to palette.textDisabled
    }
    val isActive = state is BridgeState.Running || state == BridgeState.Starting

    SettingsSectionCard(
        title = stringResource(R.string.bridge_server_status),
        icon = R.drawable.server,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(color),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(text = label, style = typography().s.semiBold, color = color)
                }
                if (state is BridgeState.Running) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.bridge_server_running_address).format(Locale.ROOT, state.ip, state.port),
                        style = typography().m.semiBold,
                        color = palette.text,
                    )
                    if (state.viaHotspot) {
                        Text(
                            text = stringResource(R.string.bridge_server_via_hotspot),
                            style = typography().xs,
                            color = palette.textSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                BridgeActionButton(
                    text = stringResource(if (isActive) R.string.bridge_server_stop else R.string.bridge_server_start),
                    containerColor = if (isActive) palette.red else palette.accent,
                    contentColor = palette.textSecondary,
                    enabled = state != BridgeState.Stopping,
                    onClick = if (isActive) onStop else onStart,
                )
                if (permissionDenied && !isActive) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.bridge_server_permission_denied),
                        style = typography().xs,
                        color = palette.red,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        },
    )
}

@Composable
private fun BridgeActionButton(
    text: String,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
        shape = uiRoundnessShape(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, style = typography().s.semiBold)
    }
}
