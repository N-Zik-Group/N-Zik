package app.n_zik.android.feature.bridge.screen

import java.util.Date
import java.util.Locale
import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.integration.bridge.state.BridgeState
import app.n_zik.android.bridge.pairing.OfferResult
import app.n_zik.android.bridge.pairing.PairedDevice
import app.n_zik.android.integration.bridge.pairing.PairingCode
import app.n_zik.android.integration.bridge.pairing.PairingQrPayload
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.controls.PageButton as Button
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.layout.modifiers.shimmerEffect

private const val TAG = "BridgePairingUi"
private const val COUNTDOWN_TICK_MS = 1_000L

/** Result line shown under the pairing card. */
private sealed interface PairingMessage {
    data object Sending : PairingMessage
    data class OfferSent(val pcName: String) : PairingMessage
    data object OfferExpired : PairingMessage
    data object Unreachable : PairingMessage
    data object NotPairingQr : PairingMessage
    data object UnsupportedVersion : PairingMessage
    data object InvalidQr : PairingMessage
    data object CameraDenied : PairingMessage
}

/** Pairs a PC through a confirmed QR offer or the manual code. */
@Composable
internal fun PairPcCard(running: BridgeState.Running, code: PairingCode?) {
    val palette = colorPalette()
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<PairingMessage?>(null) }
    var pendingPayload by remember { mutableStateOf<PairingQrPayload?>(null) }

    val onScan = rememberPairingScan(
        updateMessage = { message = it },
        onPayload = { pendingPayload = it },
    )

    // Pairing mode closed (e.g. after a successful pairing): the pending result line goes with it
    LaunchedEffect(code == null) {
        if (code == null) message = null
    }

    SettingsSectionCard(
        title = stringResource(R.string.bridge_pair_title),
        icon = R.drawable.link,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Pairing mode opens and folds back (Close, successful pairing) with an animation
                AnimatedContent(
                    targetState = code,
                    contentKey = { it != null },
                    transitionSpec = {
                        fadeIn() + expandVertically(expandFrom = Alignment.Top) togetherWith
                            fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
                    },
                    label = "pairingMode",
                ) { shown ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (shown == null) {
                            PairingButton(
                                text = stringResource(R.string.bridge_pair_open),
                                containerColor = palette.accent,
                                contentColor = palette.textSecondary,
                                onClick = {
                                    message = null
                                    BridgeServerController.openPairing()
                                },
                            )
                        } else {
                            ActiveCode(shown)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.bridge_pair_manual_hint).format(Locale.ROOT, running.ip, running.port),
                                style = typography().xs,
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            PairingButton(
                                text = stringResource(R.string.bridge_pair_scan),
                                containerColor = palette.accent,
                                contentColor = palette.textSecondary,
                                enabled = message != PairingMessage.Sending,
                                onClick = onScan,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                PairingButton(
                                    text = stringResource(R.string.bridge_pair_regenerate),
                                    containerColor = palette.background2,
                                    contentColor = palette.text,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        message = null
                                        BridgeServerController.regeneratePairingCode()
                                    },
                                )
                                PairingButton(
                                    text = stringResource(R.string.common_action_close),
                                    containerColor = palette.red,
                                    contentColor = androidx.compose.ui.graphics.Color.White,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        message = null
                                        BridgeServerController.closePairing()
                                    },
                                )
                            }
                        }
                    }
                }
                message?.let { current ->
                    Spacer(modifier = Modifier.height(8.dp))
                    val isError = current !is PairingMessage.Sending && current !is PairingMessage.OfferSent
                    Text(
                        text = messageText(current, running, code),
                        style = typography().xs,
                        color = if (isError) palette.red else palette.text,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        },
    )

    val payload = pendingPayload
    DialogPresence(target = if (payload != null && code != null) payload to code else null) { (payload, code) ->
        ConfirmationDialog(
            title = stringResource(R.string.bridge_pair_title),
            text = stringResource(R.string.bridge_pair_confirm, payload.deviceName, code.display),
            confirmText = stringResource(R.string.bridge_pair_confirm_action),
            onDismiss = { pendingPayload = null },
            onConfirm = {
                // Nothing is pushed without this explicit confirmation (contract §4.2)
                message = PairingMessage.Sending
                scope.launch {
                    message = sendPairingOffer(payload)
                }
            },
        )
    }
}

@Composable
private fun rememberPairingScan(
    updateMessage: (PairingMessage?) -> Unit,
    onPayload: (PairingQrPayload) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val scanLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents ?: return@rememberLauncherForActivityResult
        when (val parsed = PairingQrPayload.parse(contents)) {
            is PairingQrPayload.ParseResult.Valid -> {
                updateMessage(null)
                onPayload(parsed.payload)
            }
            PairingQrPayload.ParseResult.NotPairingQr -> updateMessage(PairingMessage.NotPairingQr)
            PairingQrPayload.ParseResult.UnsupportedVersion -> updateMessage(PairingMessage.UnsupportedVersion)
            PairingQrPayload.ParseResult.Invalid -> updateMessage(PairingMessage.InvalidQr)
        }
    }
    val scanPrompt = stringResource(R.string.bridge_pair_scan_prompt)
    val launchScan = {
        scanLauncher.launch(
            ScanOptions()
                .setCaptureActivity(PairingCaptureActivity::class.java)
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt(scanPrompt)
                .setBeepEnabled(false)
                .setOrientationLocked(false)
        )
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        PermissionUsageJournal.result(context, PermissionFeature.PC_PAIRING, Manifest.permission.CAMERA, granted)
        if (granted) launchScan() else updateMessage(PairingMessage.CameraDenied)
    }
    return {
        updateMessage(null)
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) launchScan() else {
            PermissionUsageJournal.request(context, PermissionFeature.PC_PAIRING, Manifest.permission.CAMERA)
            cameraLauncher.launch(Manifest.permission.CAMERA)
        }
    }
}

private suspend fun sendPairingOffer(payload: PairingQrPayload): PairingMessage? =
    when (BridgeServerController.sendOffer(payload)) {
        // The PC may already have validated: pairing mode is then closed, the toast says it
        is OfferResult.Accepted ->
            if (BridgeServerController.pairingCode.value == null) null
            else PairingMessage.OfferSent(payload.deviceName)
        OfferResult.Expired -> PairingMessage.OfferExpired
        is OfferResult.Refused, OfferResult.Unreachable -> PairingMessage.Unreachable
    }

@Composable
private fun ActiveCode(code: PairingCode) {
    val palette = colorPalette()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(code) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= code.expiresAtMs) BridgeServerController.refreshPairingCode()
            delay(COUNTDOWN_TICK_MS)
        }
    }
    val remainingSeconds = ((code.expiresAtMs - now + 999) / 1_000).coerceAtLeast(0).toInt()
    Text(
        text = stringResource(R.string.bridge_pair_code_label),
        style = typography().xs,
        color = palette.textSecondary,
    )
    Text(
        text = code.display,
        style = typography().xxl.semiBold,
        color = palette.text,
    )
    Text(
        text = stringResource(R.string.bridge_pair_expires_in, remainingSeconds),
        style = typography().xs,
        color = palette.textSecondary,
    )
}

@Composable
private fun messageText(message: PairingMessage, running: BridgeState.Running, code: PairingCode?): String =
    when (message) {
        PairingMessage.Sending -> stringResource(R.string.bridge_pair_sending)
        is PairingMessage.OfferSent -> stringResource(R.string.bridge_pair_offer_sent, message.pcName)
        PairingMessage.OfferExpired -> stringResource(R.string.bridge_pair_offer_expired)
        PairingMessage.Unreachable ->
            stringResource(R.string.bridge_pair_unreachable).format(Locale.ROOT, running.ip, running.port, code?.display.orEmpty())
        PairingMessage.NotPairingQr -> stringResource(R.string.bridge_pair_invalid_qr)
        PairingMessage.UnsupportedVersion -> stringResource(R.string.bridge_pair_unsupported_version)
        PairingMessage.InvalidQr -> stringResource(R.string.bridge_pair_invalid_payload)
        PairingMessage.CameraDenied -> stringResource(R.string.bridge_pair_camera_denied)
    }

/** "Paired devices" card: name, pairing date and Revoke (with confirmation) per device. */
@Composable
internal fun PairedDevicesCard(devices: List<PairedDevice>?) {
    val context = LocalContext.current
    val palette = colorPalette()
    val scope = rememberCoroutineScope()
    var toRevoke by remember { mutableStateOf<PairedDevice?>(null) }
    val dateFormat = remember(context) { DateFormat.getMediumDateFormat(context) }
    val timeFormat = remember(context) { DateFormat.getTimeFormat(context) }

    SettingsSectionCard(
        title = stringResource(R.string.bridge_paired_devices),
        icon = R.drawable.devices,
        headerModifier = Modifier.settingsSearchTarget(BridgePairedDevicesSettingsTarget),
        content = {
            Column(modifier = Modifier.fillMaxWidth()) {
                ShimmerSlot(devices == null, placeholder = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            ItemTextPlaceholder(null, typography().s.semiBold, width = 0.45f)
                            ItemTextPlaceholder(null, typography().xs, width = 0.65f)
                        }
                        Spacer(Modifier.width(100.dp).height(40.dp).clip(uiRoundnessShape()).shimmerEffect())
                    }
                }) {
                    Column {
                        if (devices?.isEmpty() == true) {
                            Text(
                                text = stringResource(R.string.bridge_paired_devices_empty),
                                style = typography().xs,
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        devices.orEmpty().forEach { device ->
                            val date = Date(device.pairedAtMs)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = device.deviceName, style = typography().s.semiBold, color = palette.text)
                                    Text(
                                        text = stringResource(
                                            R.string.bridge_paired_on,
                                            "${dateFormat.format(date)} ${timeFormat.format(date)}",
                                        ),
                                        style = typography().xs,
                                        color = palette.textSecondary,
                                    )
                                }
                                PairingButton(
                                    text = stringResource(R.string.bridge_revoke),
                                    containerColor = palette.red,
                                    contentColor = palette.textSecondary,
                                    fillWidth = false,
                                    onClick = { toRevoke = device },
                                )
                            }
                        }
                    }
                }
            }
        },
    )

    DialogPresence(target = toRevoke) { device ->
        ConfirmationDialog(
            title = stringResource(R.string.bridge_revoke_device_dialog_title),
            text = stringResource(R.string.bridge_revoke_confirm, device.deviceName),
            confirmText = stringResource(R.string.bridge_revoke),
            onDismiss = { toRevoke = null },
            onConfirm = {
                scope.launch {
                    runCatching { BridgeServerController.revoke(context, device.deviceId) }
                        .onFailure { Timber.tag(TAG).e(it, "Could not revoke a paired device") }
                }
            },
        )
    }
}

@Composable
private fun PairingButton(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    fillWidth: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
        shape = uiRoundnessShape(),
        modifier = (if (fillWidth) modifier.fillMaxWidth() else modifier).heightIn(min = 48.dp),
    ) {
        Text(text, style = typography().s.semiBold)
    }
}
