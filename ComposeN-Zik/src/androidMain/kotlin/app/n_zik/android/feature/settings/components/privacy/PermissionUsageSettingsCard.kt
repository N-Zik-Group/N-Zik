package app.n_zik.android.feature.settings.components.privacy

import java.text.DateFormat
import java.util.Date
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.Dialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogButtonPlacement
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsDialogSearchScope
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageEvent
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.typography
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.secondary

@Composable
fun PermissionUsageSettingsCard(modifier: Modifier = Modifier) {
    DisposableEffect(Unit) {
        onDispose { PermissionUsageDialog.hideDialog() }
    }
    var paused by rememberPreference(PermissionUsageJournal.PAUSED_KEY, false)
    SettingsSectionCard(
        title = stringResource(R.string.permissions_usage_journal),
        icon = R.drawable.history,
        modifier = modifier,
        content = {
            OtherSwitchSettingEntry(
                title = stringResource(R.string.permissions_journal_pause),
                text = stringResource(R.string.permissions_journal_pause_description),
                isChecked = paused,
                onCheckedChange = { paused = it },
                icon = R.drawable.pause,
                modifier = Modifier.settingsSearchTarget("privacy.permissions.pause"),
            )
            OtherSettingsEntry(
                title = stringResource(R.string.permissions_journal_entries),
                text = stringResource(R.string.permissions_journal_entries_description),
                icon = R.drawable.history,
                onClick = PermissionUsageDialog::showDialog,
                modifier = Modifier.settingsSearchTarget("privacy.permissions.open"),
            )
        },
    )
    PermissionUsageDialog.Render()
}

internal object PermissionUsageDialog : Dialog {
    override var isActive by mutableStateOf(false)
    override val dialogTitle: String
        @Composable get() = stringResource(R.string.permissions_usage_journal)

    fun searchOptions(): List<SettingsNestedOption> = listOf(
        SettingsNestedOption("clear", R.string.permissions_journal_clear, descriptionRes = R.string.permissions_journal_clear_description),
    )

    @Composable
    override fun DialogBody() = PermissionUsageList()

    @Composable
    override fun Render() {
        SettingsDialogSearchScope(this) {
            DialogPresence(visible = isActive) {
                val context = LocalContext.current
                val target = LocalSettingsTargets.current?.nestedTarget
                var confirmClear by remember { mutableStateOf(false) }
                DialogFrame(
                    bodyPadding = PaddingValues(horizontal = 24.dp),
                    title = dialogTitle,
                    onDismiss = ::hideDialog,
                    modifier = Modifier.testTag("permission_journal_dialog"),
                    footer = {
                        ButtonRow(buttons = listOf(
                            DialogButton(
                                text = stringResource(R.string.common_action_clear),
                                placement = DialogButtonPlacement.Start,
                                onClick = { confirmClear = true },
                                danger = true,
                                modifier = if (target != null) Modifier.settingsSearchTarget(target.id) else Modifier,
                            ),
                            DialogButton(
                                text = stringResource(R.string.common_action_close),
                                onClick = ::hideDialog,
                                danger = true,
                            ),
                        ))
                    },
                ) {
                    PermissionUsageList(Modifier.weight(1f, fill = false))
                }
                DialogPresence(visible = confirmClear) {
                    ConfirmationDialog(
                        title = stringResource(R.string.permissions_journal_clear),
                        confirmText = stringResource(R.string.common_action_clear),
                        text = stringResource(R.string.permissions_journal_clear_confirm),
                        onDismiss = { confirmClear = false },
                        onConfirm = {
                            confirmClear = false
                            if (!PermissionUsageJournal.clear(context)) {
                                Toaster.i(context.getString(R.string.permissions_journal_busy))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionUsageList(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = context.preferences
    val events: List<PermissionUsageEvent>? by remember(prefs) {
        PermissionUsageJournal.observe(prefs)
    }.collectAsStateWithLifecycle(initialValue = null)
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    val rowFade = rememberShimmerRows(events == null, 0)
    LazyColumn(
        modifier = modifier.fillMaxWidth().testTag("permission_journal_list"),
        contentPadding = PaddingValues(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (events == null) items(3, key = { "permissions-loading:$it" }, contentType = { "loading" }) {
            LazyShimmer(rowFade) { ItemTextPlaceholder(null, typography().xxs.secondary, width = 0.85f) }
        }
        if (events?.isEmpty() == true) item {
            BasicText(
                modifier = rowFade.modifier(0),
                text = stringResource(R.string.permissions_journal_empty),
                style = typography().xxs.secondary,
            )
        }
        itemsIndexed(events.orEmpty(), key = { index, _ -> index }, contentType = { _, _ -> "permission_event" }) { index, event ->
            val timestamp = dateFormat.format(Date(event.timestamp))
            BasicText(
                modifier = rowFade.modifier(index),
                text = stringResource(R.string.permissions_journal_event, timestamp,
                    stringResource(featureLabel(event.feature)), stringResource(permissionLabel(event.permission)), stringResource(eventLabel(event.kind))),
                style = typography().xxs.secondary,
            )
        }
    }
}

private fun featureLabel(feature: PermissionFeature): Int = when (feature) {
    PermissionFeature.MUSIC_RECOGNITION -> R.string.permissions_feature_music_recognition
    PermissionFeature.VOICE_SEARCH -> R.string.permissions_feature_voice_search
    PermissionFeature.VISUALIZER -> R.string.permissions_feature_visualizer
    PermissionFeature.LOCAL_LIBRARY -> R.string.permissions_feature_local_library
    PermissionFeature.AUDIO_DEVICES -> R.string.permissions_feature_audio_devices
    PermissionFeature.PLAYBACK -> R.string.permissions_feature_playback
    PermissionFeature.DOWNLOADS -> R.string.permissions_feature_downloads
    PermissionFeature.REWIND -> R.string.permissions_feature_rewind
    PermissionFeature.LISTEN_TOGETHER -> R.string.permissions_feature_listen_together
    PermissionFeature.PC_SERVER -> R.string.permissions_feature_pc_server
    PermissionFeature.PC_PAIRING -> R.string.permissions_feature_pc_pairing
    PermissionFeature.ONBOARDING -> R.string.permissions_feature_onboarding
}
private fun permissionLabel(permission: JournalPermission): Int = when (permission) {
    JournalPermission.MICROPHONE -> R.string.permissions_label_microphone
    JournalPermission.MEDIA_AUDIO -> R.string.permissions_label_media_audio
    JournalPermission.BLUETOOTH -> R.string.permissions_label_bluetooth
    JournalPermission.LOCAL_NETWORK -> R.string.permissions_label_local_network
    JournalPermission.CAMERA -> R.string.permissions_label_camera
    JournalPermission.NOTIFICATIONS -> R.string.permissions_label_notifications
}
private fun eventLabel(kind: PermissionEventKind): Int = when (kind) {
    PermissionEventKind.REQUESTED -> R.string.permissions_event_requested
    PermissionEventKind.GRANTED -> R.string.permissions_event_granted
    PermissionEventKind.DENIED -> R.string.permissions_event_denied
    PermissionEventKind.USED -> R.string.permissions_event_used
}
