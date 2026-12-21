package app.n_zik.android.feature.settings.components.accounts.discord

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.glass.controls.GlassCustomChip
import app.n_zik.android.design.glass.controls.GlassOutlinedTextField as OutlinedTextField
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSectionDivider
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.integration.discord.templates.DiscordTemplateFieldActions
import app.n_zik.android.integration.discord.templates.DiscordTemplateRenderer

/** Uses sentence-case secondary text for Discord's advanced settings groups. */
@Composable
internal fun DiscordSettingsGroup(
    title: String,
    target: String,
    showDivider: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        if (showDivider) SettingsCardSectionDivider()
        Text(
            text = title,
            style = typography().xs.semiBold.copy(colorPalette().textSecondary),
            modifier = Modifier.settingsSearchTarget(target)
                .padding(top = if (showDivider) 0.dp else 12.dp)
                .padding(start = 12.dp),
        )
        content()
    }
}

/** Edits a draft template whose empty value uses the built-in default. */
@Composable
internal fun DiscordTemplateFieldDialog(
    title: String,
    value: String,
    placeholderValue: String,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val textState = remember { mutableStateOf(value) }
    var text by textState
    val actions = remember { DiscordTemplateFieldActions(textState) }
    val palette = colorPalette()
    DefaultDialog(onDismiss = onDismiss, title = title,
        footer = {
            ButtonRow(
                buttons = listOf(
                    DialogButton(
                        text = stringResource(R.string.common_action_reset),
                        textColor = palette.textDisabled,
                        onClick = { actions.reset() }
                    ),
                    DialogButton(
                        text = stringResource(R.string.common_action_cancel),
                        onClick = onDismiss, danger = true
                    ),
                    DialogButton(
                        text = stringResource(R.string.common_action_ok),
                        primary = true,
                        onClick = { actions.confirm(onDone, onDismiss) }
                    )
                )
            )
        }
    ) {
        // Match the dialog palette so text stays readable in dark themes.

        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(placeholderValue, style = typography().s.copy(color = palette.textSecondary)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.text,
                unfocusedTextColor = palette.text,
                cursorColor = palette.accent,
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.textSecondary,
            )
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.discord_advanced_placeholders),
            style = typography().s.copy(color = palette.textSecondary)
        )
        Spacer(Modifier.height(12.dp))
        // Wrap placeholders so the end of the list remains visible on narrow screens.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DiscordTemplateRenderer.PLACEHOLDERS.forEach { placeholder ->
                GlassCustomChip(palette.accent.copy(alpha = 0.15f), onClick = { text += placeholder }) { chipModifier ->
                    Text(
                        text = placeholder,
                        style = typography().s.copy(color = palette.accent),
                        modifier = chipModifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }

    }
}
