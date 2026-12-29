package app.n_zik.android.feature.settings.components.general

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toggles.NzikCheckbox
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

@Composable
internal fun PlaybackQualityEntry() {
    var open by remember { mutableStateOf(false) }
    val title = stringResource(R.string.settings_playback_audio_quality_label)
    OtherSettingsEntry(
        modifier = Modifier.settingsSearchTarget("general.player_controls.show_audio_quality"),
        title = title,
        text = stringResource(R.string.settings_playback_audio_quality_description),
        icon = R.drawable.audio_quality,
        onClick = { open = true },
    )
    DialogPresence(visible = open) {
        val close = { open = false }
        DefaultDialog(onDismiss = close, title = title, footer = {
            ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_close), close, danger = true)))
        }) {
            QualityOption(miniPlayerQualityKey, stringResource(R.string.settings_playback_audio_quality_mini))
            QualityOption(playerMenuQualityKey, stringResource(R.string.settings_playback_audio_quality_menu))
            QualityOption(playerTimelineQualityKey, stringResource(R.string.settings_playback_audio_quality_player))
        }
    }
}

@Composable
private fun QualityOption(key: String, label: String) {
    var enabled by rememberPreference(key, true)
    Row(
        Modifier.fillMaxWidth()
            .toggleable(
                value = enabled,
                interactionSource = null,
                indication = shapedPressIndication(uiRoundnessShape()),
                role = Role.Checkbox,
                onValueChange = { enabled = it },
            )
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, Modifier.weight(1f), style = typography().s)
        NzikCheckbox(enabled, onCheckedChange = null)
    }
}
