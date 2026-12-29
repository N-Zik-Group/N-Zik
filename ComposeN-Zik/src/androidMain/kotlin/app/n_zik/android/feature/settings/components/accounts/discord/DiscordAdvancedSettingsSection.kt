package app.n_zik.android.feature.settings.components.accounts.discord

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.data.settings.rememberEncryptedPreference
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.normalizedSettingsText
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.integration.discord.presence.DiscordActivityBuilder
import app.n_zik.android.integration.discord.settings.DiscordRefreshIntervalEntry
import app.n_zik.android.integration.discord.settings.discordAdvancedActivityTypeKey
import app.n_zik.android.integration.discord.settings.discordAdvancedDetailsTemplateKey
import app.n_zik.android.integration.discord.settings.discordAdvancedIdleCloseEnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedLargeImageTextKey
import app.n_zik.android.integration.discord.settings.discordAdvancedNameKey
import app.n_zik.android.integration.discord.settings.discordAdvancedPauseClearEnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedPausePresenceEnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedPauseTemplateKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowArtworkKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowDetailsKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowSmallImageKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowStateKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowTimestampsKey
import app.n_zik.android.integration.discord.settings.discordAdvancedSmallImageTextKey
import app.n_zik.android.integration.discord.settings.discordAdvancedStateTemplateKey

/** Configures presence templates, visible sections, buttons and connection timing. */
@Composable
internal fun DiscordAdvancedSection(search: Search) {
    val query = normalizedSettingsText(search.inputValue)

    var activityType by rememberEncryptedPreference(discordAdvancedActivityTypeKey, 2)
    val pausePresenceEnabledState = rememberEncryptedPreference(discordAdvancedPausePresenceEnabledKey, true)
    var activityName by rememberEncryptedPreference(discordAdvancedNameKey, "")
    val stateTemplateState = rememberEncryptedPreference(discordAdvancedStateTemplateKey, "")
    val detailsTemplateState = rememberEncryptedPreference(discordAdvancedDetailsTemplateKey, "")
    val pauseTemplateState = rememberEncryptedPreference(discordAdvancedPauseTemplateKey, "")
    val firstButton = rememberDiscordButtonSettings(DiscordButtonSpec.First)
    val secondButton = rememberDiscordButtonSettings(DiscordButtonSpec.Second)
    val showStateState = rememberEncryptedPreference(discordAdvancedShowStateKey, true)
    val showDetailsState = rememberEncryptedPreference(discordAdvancedShowDetailsKey, true)
    val showArtworkState = rememberEncryptedPreference(discordAdvancedShowArtworkKey, true)
    val showSmallImageState = rememberEncryptedPreference(discordAdvancedShowSmallImageKey, true)
    var showTimestamps by rememberEncryptedPreference(discordAdvancedShowTimestampsKey, true)
    val largeImageTextState = rememberEncryptedPreference(discordAdvancedLargeImageTextKey, "")
    val smallImageTextState = rememberEncryptedPreference(discordAdvancedSmallImageTextKey, "")
    val pauseClearEnabledState = rememberEncryptedPreference(discordAdvancedPauseClearEnabledKey, true)
    var idleCloseEnabled by rememberEncryptedPreference(discordAdvancedIdleCloseEnabledKey, true)

    var showActivityTypeDialog by remember { mutableStateOf(false) }
    var showNameDialog by remember { mutableStateOf(false) }
    val showStateDialogState = remember { mutableStateOf(false) }
    val showDetailsDialogState = remember { mutableStateOf(false) }
    val showPauseDialogState = remember { mutableStateOf(false) }

    val showLargeImageTextDialogState = remember { mutableStateOf(false) }
    val showSmallImageTextDialogState = remember { mutableStateOf(false) }

    val activityTypeLabel = discordActivityLabel(activityType)

    val showGroupDividers = search.inputValue.isBlank()
    Column {

        DiscordSettingsGroup(title = stringResource(R.string.discord_advanced_group_identity), target = "accounts.social_discord.section.identity") {
            if (search.matchesSetting(R.string.discord_activity_type)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_activity_type"),
                    title = stringResource(R.string.discord_activity_type),
                    text = stringResource(R.string.discord_activity_type_description),
                    selectedValueText = activityTypeLabel,
                    icon = R.drawable.play,
                    onClick = { showActivityTypeDialog = true }
                )
            }
            if (search.matchesSetting(R.string.discord_advanced_name)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_name"),
                    title = stringResource(R.string.discord_advanced_name),
                    text = stringResource(R.string.discord_activity_name_description),
                    selectedValueText = activityName.ifEmpty { stringResource(R.string.discord_presence_name) },
                    icon = R.drawable.text,
                    onClick = { showNameDialog = true }
                )
            }
        }
        DiscordLineEntries(
            search = search,
            showGroupDividers = showGroupDividers,
            pausePresenceEnabledState = pausePresenceEnabledState,
            pauseClearEnabledState = pauseClearEnabledState,
            showDetailsState = showDetailsState,
            showStateState = showStateState,
            showDetailsDialogState = showDetailsDialogState,
            showStateDialogState = showStateDialogState,
            showPauseDialogState = showPauseDialogState,
            stateTemplateState = stateTemplateState,
            detailsTemplateState = detailsTemplateState,
            pauseTemplateState = pauseTemplateState,
        )
        DiscordImageEntries(
            search = search,
            showGroupDividers = showGroupDividers,
            showArtworkState = showArtworkState,
            showSmallImageState = showSmallImageState,
            showSmallImageTextDialogState = showSmallImageTextDialogState,
            showLargeImageTextDialogState = showLargeImageTextDialogState,
            largeImageTextState = largeImageTextState,
            smallImageTextState = smallImageTextState,
        )
        DiscordSettingsGroup(title = stringResource(R.string.discord_advanced_group_progress), target = "accounts.social_discord.section.progress", showDivider = showGroupDividers) {
            if (search.matchesSetting(R.string.discord_advanced_show_timestamps)) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_show_timestamps"),
                    title = stringResource(R.string.discord_advanced_show_timestamps),
                    text = stringResource(R.string.discord_advanced_show_timestamps_description),
                    isChecked = showTimestamps,
                    onCheckedChange = { showTimestamps = it },
                    icon = R.drawable.playbackduration
                )
            }
        }
        DiscordSettingsGroup(title = stringResource(R.string.discord_advanced_group_buttons), target = "accounts.social_discord.section.buttons", showDivider = showGroupDividers) {
            DiscordButtonEntries(firstButton, query)
            DiscordButtonEntries(secondButton, query)
        }
        DiscordSettingsGroup(title = stringResource(R.string.discord_advanced_group_connection), target = "accounts.social_discord.section.connection", showDivider = showGroupDividers) {
            if (search.matchesSetting(R.string.discord_advanced_idle_close)) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_idle_close"),
                    title = stringResource(R.string.discord_advanced_idle_close),
                    text = stringResource(R.string.discord_advanced_idle_close_description),
                    isChecked = idleCloseEnabled,
                    onCheckedChange = { idleCloseEnabled = it },
                    icon = R.drawable.link
                )
            }
            // The manager reads the interval on each tick so edits apply live.
            if (search.inputValue.isBlank() || listOf(
                    stringResource(R.string.discord_advanced_refresh_interval),
                    stringResource(R.string.discord_advanced_refresh_interval_description),
                ).any { normalizedSettingsText(it).contains(query) }
            ) {
                DiscordRefreshIntervalEntry(Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_refresh_interval"))
            }
        }
    }

    DialogPresence(visible = showActivityTypeDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.discord_activity_type),
            selectedValue = activityType,
            values = listOf(2, 0, 3, 5),
            onValueSelected = { activityType = it },
            onDismiss = { showActivityTypeDialog = false },
            valueText = { discordActivityLabel(it) }
        )
    }
    DialogPresence(visible = showNameDialog) {
        DiscordTemplateFieldDialog(
            title = stringResource(R.string.discord_advanced_name),
            value = activityName,
            placeholderValue = stringResource(R.string.discord_presence_name),
            onDone = { activityName = it },
            onDismiss = { showNameDialog = false }
        )
    }
    DiscordLineDialogs(
        showDetailsDialogState = showDetailsDialogState,
        showStateDialogState = showStateDialogState,
        showPauseDialogState = showPauseDialogState,
        stateTemplateState = stateTemplateState,
        detailsTemplateState = detailsTemplateState,
        pauseTemplateState = pauseTemplateState,
    )
    DiscordButtonDialogs(firstButton)
    DiscordButtonDialogs(secondButton)
    DiscordImageDialogs(
        showSmallImageTextDialogState = showSmallImageTextDialogState,
        showLargeImageTextDialogState = showLargeImageTextDialogState,
        largeImageTextState = largeImageTextState,
        smallImageTextState = smallImageTextState,
    )
}

@Composable
private fun DiscordLineEntries(
    search: Search,
    showGroupDividers: Boolean,
    pausePresenceEnabledState: MutableState<Boolean>,
    pauseClearEnabledState: MutableState<Boolean>,
    showDetailsState: MutableState<Boolean>,
    showStateState: MutableState<Boolean>,
    showDetailsDialogState: MutableState<Boolean>,
    showStateDialogState: MutableState<Boolean>,
    showPauseDialogState: MutableState<Boolean>,
    stateTemplateState: MutableState<String>,
    detailsTemplateState: MutableState<String>,
    pauseTemplateState: MutableState<String>,
) {
    var pausePresenceEnabled by pausePresenceEnabledState
    var pauseClearEnabled by pauseClearEnabledState
    var showDetails by showDetailsState
    var showState by showStateState
    var showDetailsDialog by showDetailsDialogState
    var showStateDialog by showStateDialogState
    var showPauseDialog by showPauseDialogState
    val stateTemplate by stateTemplateState
    val detailsTemplate by detailsTemplateState
    val pauseTemplate by pauseTemplateState

    DiscordSettingsGroup(title = stringResource(R.string.discord_advanced_group_lines), target = "accounts.social_discord.section.lines", showDivider = showGroupDividers) {
        // Keep the toggle reachable while the linked template is hidden.

        if (search.matchesSetting(R.string.discord_advanced_show_details)) {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_show_details"),
                title = stringResource(R.string.discord_advanced_show_details),
                text = stringResource(R.string.discord_advanced_show_details_description),
                isChecked = showDetails,
                onCheckedChange = { showDetails = it },
                icon = R.drawable.musical_notes
            )
        }
        SettingsEntryVisibility(visible = showDetails) {
            if (search.matchesSetting(R.string.discord_advanced_details)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_details"),
                    title = stringResource(R.string.discord_advanced_details),
                    text = stringResource(R.string.discord_details_template_description),
                    selectedValueText = detailsTemplate.ifEmpty { DiscordActivityBuilder.DEFAULT_DETAILS_TEMPLATE },
                    icon = R.drawable.text,
                    onClick = { showDetailsDialog = true }
                )
            }
        }
        if (search.matchesSetting(R.string.discord_advanced_show_state)) {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_show_state"),
                title = stringResource(R.string.discord_advanced_show_state),
                text = stringResource(R.string.discord_advanced_show_state_description),
                isChecked = showState,
                onCheckedChange = { showState = it },
                icon = R.drawable.artist
            )
        }
        SettingsEntryVisibility(visible = showState) {
            if (search.matchesSetting(R.string.discord_advanced_state)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_state"),
                    title = stringResource(R.string.discord_advanced_state),
                    text = stringResource(R.string.discord_state_template_description),
                    selectedValueText = stateTemplate.ifEmpty { DiscordActivityBuilder.DEFAULT_STATE_TEMPLATE },
                    icon = R.drawable.text,
                    onClick = { showStateDialog = true }
                )
            }
        }

        if (search.matchesSetting(R.string.discord_pause_presence)) {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_pause_presence"),
                title = stringResource(R.string.discord_pause_presence),
                text = stringResource(R.string.discord_pause_presence_description),
                isChecked = pausePresenceEnabled,
                onCheckedChange = { pausePresenceEnabled = it },
                icon = R.drawable.pause
            )
        }
        SettingsEntryVisibility(visible = showDetails && pausePresenceEnabled) {
            if (search.matchesSetting(R.string.discord_advanced_pause)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_pause"),
                    title = stringResource(R.string.discord_advanced_pause),
                    text = stringResource(R.string.discord_pause_template_description),
                    selectedValueText = pauseTemplate.ifEmpty { stringResource(R.string.discord_presence_pause_default) },
                    icon = R.drawable.text,
                    onClick = { showPauseDialog = true }
                )
            }
        }
        // Auto-clear only applies when paused presence is disabled.

        SettingsEntryVisibility(visible = !pausePresenceEnabled) {
            if (search.matchesSetting(R.string.discord_advanced_pause_auto_clear)) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_pause_auto_clear"),
                    title = stringResource(R.string.discord_advanced_pause_auto_clear),
                    text = stringResource(R.string.discord_advanced_pause_auto_clear_description),
                    isChecked = pauseClearEnabled,
                    onCheckedChange = { pauseClearEnabled = it },
                    icon = R.drawable.trash
                )
            }
        }
    }
}

@Composable
private fun DiscordImageEntries(
    search: Search,
    showGroupDividers: Boolean,
    showArtworkState: MutableState<Boolean>,
    showSmallImageState: MutableState<Boolean>,
    showSmallImageTextDialogState: MutableState<Boolean>,
    showLargeImageTextDialogState: MutableState<Boolean>,
    largeImageTextState: MutableState<String>,
    smallImageTextState: MutableState<String>,
) {
    var showArtwork by showArtworkState
    var showSmallImage by showSmallImageState
    var showSmallImageTextDialog by showSmallImageTextDialogState
    var showLargeImageTextDialog by showLargeImageTextDialogState
    val largeImageText by largeImageTextState
    val smallImageText by smallImageTextState

    DiscordSettingsGroup(title = stringResource(R.string.discord_advanced_group_images), target = "accounts.social_discord.section.images", showDivider = showGroupDividers) {
        if (search.matchesSetting(R.string.discord_advanced_show_artwork)) {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_show_artwork"),
                title = stringResource(R.string.discord_advanced_show_artwork),
                text = stringResource(R.string.discord_advanced_show_artwork_description),
                isChecked = showArtwork,
                onCheckedChange = { showArtwork = it },
                icon = R.drawable.image
            )
        }

        SettingsEntryVisibility(visible = showArtwork) {
            if (search.matchesSetting(R.string.discord_advanced_image_text)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_image_text"),
                    title = stringResource(R.string.discord_advanced_image_text),
                    text = stringResource(R.string.discord_artwork_tooltip_description),
                    selectedValueText = largeImageText.ifEmpty { DiscordActivityBuilder.DEFAULT_LARGE_IMAGE_TEXT_TEMPLATE },
                    icon = R.drawable.text,
                    onClick = { showLargeImageTextDialog = true }
                )
            }
        }
        if (search.matchesSetting(R.string.discord_advanced_show_small_image)) {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_show_small_image"),
                title = stringResource(R.string.discord_advanced_show_small_image),
                text = stringResource(R.string.discord_advanced_show_small_image_description),
                isChecked = showSmallImage,
                onCheckedChange = { showSmallImage = it },
                icon = R.drawable.ic_launcher,
                iconTint = Color.Unspecified,
            )
        }
        SettingsEntryVisibility(visible = showSmallImage) {
            if (search.matchesSetting(R.string.discord_advanced_logo_text)) {
                // The manager resolves the version placeholder when it builds the presence.
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("accounts.social_discord.discord_advanced_logo_text"),
                    title = stringResource(R.string.discord_advanced_logo_text),
                    text = stringResource(R.string.discord_logo_tooltip_description),
                    selectedValueText = smallImageText.ifEmpty { DiscordActivityBuilder.DEFAULT_LOGO_TEXT_TEMPLATE },
                    icon = R.drawable.text,
                    onClick = { showSmallImageTextDialog = true }
                )
            }
        }
    }
}

@Composable
private fun DiscordLineDialogs(
    showDetailsDialogState: MutableState<Boolean>,
    showStateDialogState: MutableState<Boolean>,
    showPauseDialogState: MutableState<Boolean>,
    stateTemplateState: MutableState<String>,
    detailsTemplateState: MutableState<String>,
    pauseTemplateState: MutableState<String>,
) {
    var showDetailsDialog by showDetailsDialogState
    var showStateDialog by showStateDialogState
    var showPauseDialog by showPauseDialogState
    var stateTemplate by stateTemplateState
    var detailsTemplate by detailsTemplateState
    var pauseTemplate by pauseTemplateState

    DialogPresence(visible = showStateDialog) {
        DiscordTemplateFieldDialog(
            title = stringResource(R.string.discord_advanced_state),
            value = stateTemplate,
            placeholderValue = DiscordActivityBuilder.DEFAULT_STATE_TEMPLATE,
            onDone = { stateTemplate = it },
            onDismiss = { showStateDialog = false }
        )
    }
    DialogPresence(visible = showDetailsDialog) {
        DiscordTemplateFieldDialog(
            title = stringResource(R.string.discord_advanced_details),
            value = detailsTemplate,
            placeholderValue = DiscordActivityBuilder.DEFAULT_DETAILS_TEMPLATE,
            onDone = { detailsTemplate = it },
            onDismiss = { showDetailsDialog = false }
        )
    }
    DialogPresence(visible = showPauseDialog) {
        DiscordTemplateFieldDialog(
            title = stringResource(R.string.discord_advanced_pause),
            value = pauseTemplate,
            placeholderValue = stringResource(R.string.discord_presence_pause_default),
            onDone = { pauseTemplate = it },
            onDismiss = { showPauseDialog = false }
        )
    }
}

@Composable
private fun DiscordImageDialogs(
    showSmallImageTextDialogState: MutableState<Boolean>,
    showLargeImageTextDialogState: MutableState<Boolean>,
    largeImageTextState: MutableState<String>,
    smallImageTextState: MutableState<String>,
) {
    var showSmallImageTextDialog by showSmallImageTextDialogState
    var showLargeImageTextDialog by showLargeImageTextDialogState
    var largeImageText by largeImageTextState
    var smallImageText by smallImageTextState

    DialogPresence(visible = showLargeImageTextDialog) {
        DiscordTemplateFieldDialog(
            title = stringResource(R.string.discord_advanced_image_text),
            value = largeImageText,
            placeholderValue = DiscordActivityBuilder.DEFAULT_LARGE_IMAGE_TEXT_TEMPLATE,
            onDone = { largeImageText = it },
            onDismiss = { showLargeImageTextDialog = false }
        )
    }
    DialogPresence(visible = showSmallImageTextDialog) {
        DiscordTemplateFieldDialog(
            title = stringResource(R.string.discord_advanced_logo_text),
            value = smallImageText,
            placeholderValue = DiscordActivityBuilder.DEFAULT_LOGO_TEXT_TEMPLATE,
            onDone = { smallImageText = it },
            onDismiss = { showSmallImageTextDialog = false }
        )
    }
}
