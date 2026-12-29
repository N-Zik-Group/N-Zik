package app.n_zik.android.feature.settings.dialog.stream

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.feature.settings.components.common.reset.settingsPlayerRestartRequest
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.settings.preferredStreamClientKey
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.data.settings.streamClientRestartNeededKey

object PreferredStreamClientDialog : ContentFramedDialog {

    override val dialogTitle: String
        @Composable
        get() = stringResource(R.string.settings_stream_preferred_client_title)

    override var isActive: Boolean by mutableStateOf(false)

    @Composable
    override fun DialogBody() {
        val context = LocalContext.current
        val requestPlayerRestart = settingsPlayerRestartRequest()
        val binder = LocalPlayerServiceBinder.current
        val prefs = remember { context.getSharedPreferences("preferences", Context.MODE_PRIVATE) }
        val savedPref = remember { prefs.getString(preferredStreamClientKey, "WEB_REMIX") ?: "WEB_REMIX" }

        var selectedClient by remember { mutableStateOf(savedPref) }

        val options = listOf(
            Triple("ANDROID_VR", stringResource(R.string.network_stream_client_android_vr), stringResource(R.string.network_stream_client_android_vr_description)),
            Triple("WEB_REMIX", stringResource(R.string.network_stream_client_web_remix), stringResource(R.string.network_stream_client_youtube_music_web_description))
        )

        DialogFrame(onDismiss = ::hideDialog, title = dialogTitle, bodyPadding = PaddingValues(0.dp),
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = stringResource(R.string.common_action_reset),
                        enabled = selectedClient != "WEB_REMIX",
                        textColor = colorPalette().textDisabled,
                        onClick = {
                            selectedClient = "WEB_REMIX"
                        }
                    ),
                    DialogButton(
                        text = stringResource(R.string.common_action_cancel),
                        onClick = { hideDialog() },
                        danger = true
                    ),
                    DialogButton(
                        text = stringResource(R.string.common_action_apply),
                        onClick = {
                            if (selectedClient != savedPref) {
                                prefs.edit().putString(preferredStreamClientKey, selectedClient).apply()
                                prefs.edit().putBoolean(streamClientRestartNeededKey, true).apply()
                                requestPlayerRestart()
                                invalidateStreamSettings(binder)
                            }
                            hideDialog()
                        },
                        primary = true
                    )
                )
            )
        }) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .selectableGroup()
                        .padding(24.dp)
                ) {
                    options.forEach { (value, title, description) ->
                        val selected = selectedClient == value
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(uiRoundnessShape())
                                .selectable(selected = selected, role = Role.RadioButton) { selectedClient = value }
                                .padding(vertical = 8.dp, horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colorPalette().text,
                                    unselectedColor = colorPalette().textSecondary
                                ),
                                modifier = Modifier.size(20.dp)
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = typography().xs.semiBold,
                                    color = colorPalette().text
                                )
                                Text(
                                    text = description,
                                    style = typography().xxs,
                                    color = colorPalette().textSecondary
                                )
                            }
                        }
                    }
                }

            }
        }
    }

    fun reset(context: Context) {
        val prefs = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        prefs.edit().putString(preferredStreamClientKey, "WEB_REMIX").apply()
    }
}
