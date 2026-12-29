package app.n_zik.android.feature.settings.components.accounts.discord

import android.content.res.Resources
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.data.settings.rememberEncryptedPreference
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.search.normalizedSettingsText
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.integration.discord.presence.DiscordActivityBuilder
import app.n_zik.android.integration.discord.settings.discordAdvancedButton1EnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedButton1LabelKey
import app.n_zik.android.integration.discord.settings.discordAdvancedButton1UrlKey
import app.n_zik.android.integration.discord.settings.discordAdvancedButton2EnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedButton2LabelKey
import app.n_zik.android.integration.discord.settings.discordAdvancedButton2UrlKey

internal enum class DiscordButtonSpec(
    val enabledKey: String,
    val labelKey: String,
    val urlKey: String,
    val target: String,
    val title: Int,
    val description: Int,
    val icon: Int,
    val label: DiscordButtonField,
    val url: DiscordButtonField,
    val labelDescription: Int,
    val urlDescription: Int,
    val defaultLabel: Int,
    val defaultUrl: String,
) {
    First(
        discordAdvancedButton1EnabledKey,
        discordAdvancedButton1LabelKey,
        discordAdvancedButton1UrlKey,
        "accounts.social_discord.discord_advanced_button1",
        R.string.discord_advanced_button1,
        R.string.discord_first_button_enabled_description,
        R.drawable.github_icon,
        DiscordButtonField.FirstLabel,
        DiscordButtonField.FirstUrl,
        R.string.discord_first_button_label_description,
        R.string.discord_first_button_url_description,
        R.string.discord_presence_button_get_nzik,
        DiscordActivityBuilder.DEFAULT_BUTTON1_URL,
    ),
    Second(
        discordAdvancedButton2EnabledKey,
        discordAdvancedButton2LabelKey,
        discordAdvancedButton2UrlKey,
        "accounts.social_discord.discord_advanced_button2",
        R.string.discord_advanced_button2,
        R.string.discord_second_button_enabled_description,
        R.drawable.ytmusic,
        DiscordButtonField.SecondLabel,
        DiscordButtonField.SecondUrl,
        R.string.discord_second_button_label_description,
        R.string.discord_second_button_url_description,
        R.string.discord_presence_button_listen_ytmusic,
        DiscordActivityBuilder.DEFAULT_BUTTON2_URL,
    ),
}

internal class DiscordButtonSettings(
    val spec: DiscordButtonSpec,
    enabled: MutableState<Boolean>,
    label: MutableState<String>,
    url: MutableState<String>,
) {
    var enabled by enabled
    var label by label
    var url by url
    var showLabel by mutableStateOf(false)
    var showUrl by mutableStateOf(false)
}

@Composable
internal fun rememberDiscordButtonSettings(spec: DiscordButtonSpec): DiscordButtonSettings {
    val enabled = rememberEncryptedPreference(spec.enabledKey, true)
    val label = rememberEncryptedPreference(spec.labelKey, "")
    val url = rememberEncryptedPreference(spec.urlKey, "")
    return remember(spec, enabled, label, url) { DiscordButtonSettings(spec, enabled, label, url) }
}

private fun DiscordButtonField.matches(resources: Resources, query: String): Boolean =
    normalizedSettingsText(title(resources::getString)).contains(query) ||
        normalizedSettingsText(title(resources::getString, separator = " ")).contains(query) ||
        normalizedSettingsText(resources.getString(fieldRes)).contains(query)

@Composable
internal fun DiscordButtonEntries(button: DiscordButtonSettings, query: String) {
    val resources = LocalResources.current
    val spec = button.spec
    val matchesLabel = spec.label.matches(resources, query)
    val matchesUrl = spec.url.matches(resources, query)
    if (normalizedSettingsText(stringResource(spec.title)).contains(query) || matchesLabel || matchesUrl) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget(spec.target),
            title = stringResource(spec.title),
            text = stringResource(spec.description),
            isChecked = button.enabled,
            onCheckedChange = { button.enabled = it },
            icon = spec.icon
        )
    }
    // Stack the entries because AnimatedVisibility lays its children out in a Box.

    SettingsEntryVisibility(visible = button.enabled) {
        Column {
            if (matchesLabel) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget(spec.label.targetId),
                    title = spec.label.title(resources::getString),
                    text = stringResource(spec.labelDescription),
                    selectedValueText = button.label.ifEmpty { stringResource(spec.defaultLabel) },
                    icon = R.drawable.text,
                    onClick = { button.showLabel = true }
                )
            }
            if (matchesUrl) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget(spec.url.targetId),
                    title = spec.url.title(resources::getString),
                    text = stringResource(spec.urlDescription),
                    selectedValueText = button.url.ifEmpty { spec.defaultUrl },
                    icon = R.drawable.open,
                    onClick = { button.showUrl = true }
                )
            }
        }
    }
}

@Composable
internal fun DiscordButtonDialogs(button: DiscordButtonSettings) {
    val resources = LocalResources.current
    val spec = button.spec
    DialogPresence(visible = button.showLabel) {
        DiscordTemplateFieldDialog(
            title = spec.label.title(resources::getString),
            value = button.label,
            placeholderValue = stringResource(spec.defaultLabel),
            onDone = { button.label = it },
            onDismiss = { button.showLabel = false }
        )
    }
    DialogPresence(visible = button.showUrl) {
        DiscordTemplateFieldDialog(
            title = spec.url.title(resources::getString),
            value = button.url,
            placeholderValue = spec.defaultUrl,
            onDone = { button.url = it },
            onDismiss = { button.showUrl = false }
        )
    }
}
