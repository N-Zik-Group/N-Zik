package app.n_zik.android.feature.settings.components.appearance.cards

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.data.settings.SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.playerOpeningModeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.rememberQueueScrollPositionKey
import app.n_zik.android.data.settings.showNextSongsInPlayerKey
import app.n_zik.android.data.settings.showalbumcoverKey
import app.n_zik.android.data.settings.showsongsKey
import app.n_zik.android.data.settings.swipeUpQueueKey
import app.n_zik.android.data.settings.tapqueueKey
import app.n_zik.android.data.settings.topPaddingKey
import app.n_zik.android.data.settings.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.feature.library.options.SongsNumber
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.feature.player.options.PlayerOpeningMode
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.index.PlayerActionBarWidthSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.PlayerOpeningModeSettingsTarget
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.settingsEntrySearchIndex
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.settings.dialog.player.PlayerActionBarSettingsDialog
import app.n_zik.android.feature.settings.dialog.toolbar.appearanceToolbarSettingsDialogs

@UnstableApi
@Composable
internal fun AppearanceActionBarCard(search: Search) {
    val transparentBackgroundState = rememberPreference(transparentBackgroundPlayerActionBarKey, true)
    val widthPresetState = rememberPreference(playerActionBarWidthKey, PlayerActionBarWidth.Medium)
    val followsTimelineState = rememberPreference(playerActionBarFollowsTimelineKey, false)
    val evenlySpacedState = rememberPreference(actionspacedevenlyKey, SPARSE_BOTTOM_ACTIONS_SPACED_EVENLY_DEFAULT)
    val queuePreviewEnabledState = rememberPreference(showNextSongsInPlayerKey, false)
    val queuePreviewSongCountState = rememberPreference(showsongsKey, SongsNumber.`2`)
    val queuePreviewArtworkState = rememberPreference(showalbumcoverKey, true)
    val tapQueueState = rememberPreference(tapqueueKey, true)
    val swipeUpQueueState = rememberPreference(swipeUpQueueKey, true)
    val rememberQueueScrollState = rememberPreference(rememberQueueScrollPositionKey, true)
    val openingModeState = rememberPreference(playerOpeningModeKey, PlayerOpeningMode.Audio)
    val topPaddingState = rememberPreference(topPaddingKey, true)
    val context = LocalContext.current
    val query = search.inputValue
    val title = stringResource(R.string.settings_section_player_action_bar_title)
    val showAll = query.isBlank() || title.contains(query, ignoreCase = true)
    val filter = PlayerActionsFilter(context, query, showAll)
    val queue = filter.queueMatches()
    val showPlayerActions = filter.matchesPlayerActions()
    val appearance = filter.appearanceMatches(isLandscape)
    val toolbarDialogs = filter.toolbarDialogs()
    val showCustomization = showPlayerActions || toolbarDialogs.isNotEmpty()
    val showAppearance = appearance.visible
    val showQueue = queue.visible(queuePreviewEnabledState.value)

    AnimatedVisibility(
        visible = showCustomization || showAppearance || showQueue,
        enter = settingsCardEnter,
        exit = settingsCardExit,
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("appearance.card.actionBar"),
            title = title,
            icon = R.drawable.ellipsis_vertical,
            content = {
                if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_action_customization, "appearance.player_action_bar.section.customization", showDivider = false)
                if (showPlayerActions) OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("appearance.player_action_bar.player_action_bar_buttons"),
                    icon = R.drawable.ellipsis_vertical,
                    title = stringResource(R.string.settings_toolbar_player_action_bar_configure),
                    text = stringResource(R.string.settings_toolbar_player_action_bar_description),
                    onClick = PlayerActionBarSettingsDialog::showDialog,
                )

                toolbarDialogs.forEach { dialog ->
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget(dialog.entryId),
                        icon = dialog.icon,
                        title = stringResource(dialog.label),
                        text = stringResource(R.string.settings_library_toolbar_customization_description),
                        onClick = dialog::showDialog,
                    )
                }

                if (showCustomization && showAppearance) SearchableSettingsSectionHeading(R.string.settings_group_action_appearance, "appearance.player_action_bar.section.appearance")

                ActionBarAppearanceEntries(
                    appearance = appearance,
                    context = context,
                    transparentBackgroundState = transparentBackgroundState,
                    followsTimelineState = followsTimelineState,
                    evenlySpacedState = evenlySpacedState,
                    topPaddingState = topPaddingState,
                    widthPresetState = widthPresetState,
                    openingModeState = openingModeState,
                )

                if (showQueue && (showCustomization || showAppearance)) SearchableSettingsSectionHeading(R.string.settings_group_queue_preview, "appearance.player_action_bar.section.queue_preview")

                QueuePreviewEntries(
                    queue = queue,
                    queuePreviewEnabledState = queuePreviewEnabledState,
                    queuePreviewArtworkState = queuePreviewArtworkState,
                    queuePreviewSongCountState = queuePreviewSongCountState,
                )
                QueueGestureEntries(queue, tapQueueState, swipeUpQueueState, rememberQueueScrollState)
            },
        )
    }
}

private class PlayerActionsFilter(
    private val context: Context,
    private val query: String,
    private val showAll: Boolean,
) {
    private val appearanceMatches = matches(R.string.settings_group_action_appearance)
    private val customizationMatches = matches(R.string.settings_group_action_customization)
    private val queueMatches = matches(R.string.settings_group_queue_preview)

    private fun matches(vararg labels: Int): Boolean =
        showAll || labels.any { context.getString(it).contains(query, ignoreCase = true) }

    fun queueMatches(): QueueMatches = QueueMatches(
        showQueuePreview = queueMatches || matches(R.string.settings_player_next_queue_visible_label),
        showQueuePreviewSongCount = queueMatches || matches(R.string.settings_player_queue_visible_count_label),
        showQueuePreviewArtwork = queueMatches || matches(R.string.settings_player_album_cover_visible_label),
        showTap = queueMatches || matches(R.string.settings_player_queue_tap_to_open_label),
        showSwipe = queueMatches || matches(R.string.settings_player_queue_swipe_up_label),
        showQueueScroll = queueMatches || matches(
            R.string.settings_player_queue_remember_scroll_label,
            R.string.settings_player_queue_remember_scroll_description,
        ),
    )

    fun matchesPlayerActions(): Boolean =
        customizationMatches || matches(
            R.string.settings_toolbar_player_action_bar_configure,
            R.string.settings_toolbar_player_action_bar_description,
            R.string.player_position_top_label,
            R.string.player_position_bottom_label,
        ) || PlayerActionBarSettingsDialog.searchOptions().any { matches(it.labelRes) }

    fun appearanceMatches(landscape: Boolean): ActionAppearanceMatches {
        val indexedMatches = if (appearanceMatches) emptyList() else settingsEntrySearchIndex(context.resources).search(query)
        return ActionAppearanceMatches(
            showBackground = appearanceMatches || matches(R.string.settings_player_action_bar_transparent_background_label),
            showSpacing = appearanceMatches || indexedMatches.any { it.id == "appearance.player_action_bar.actionspacedevenly" },
            showWidth = appearanceMatches || indexedMatches.any { it.id == PlayerActionBarWidthSettingsTarget },
            showOpeningMode = appearanceMatches || indexedMatches.any { it.id == PlayerOpeningModeSettingsTarget },
            showTopPadding = !landscape && (appearanceMatches || matches(
                R.string.settings_lyrics_top_spacing_label,
                R.string.player_top_spacing_description,
            )),
        )
    }

    fun toolbarDialogs() = appearanceToolbarSettingsDialogs.filter { dialog ->
        customizationMatches || matches(dialog.label) || dialog.searchOptions().any { matches(it.labelRes) }
    }
}

@Immutable
private data class ActionAppearanceMatches(
    val showBackground: Boolean,
    val showSpacing: Boolean,
    val showWidth: Boolean,
    val showOpeningMode: Boolean,
    val showTopPadding: Boolean,
) {
    val visible: Boolean get() = showBackground || showWidth || showSpacing || showOpeningMode || showTopPadding
}

@Immutable
private data class QueueMatches(
    val showQueuePreview: Boolean,
    val showQueuePreviewSongCount: Boolean,
    val showQueuePreviewArtwork: Boolean,
    val showTap: Boolean,
    val showSwipe: Boolean,
    val showQueueScroll: Boolean,
) {
    fun visible(enabled: Boolean): Boolean = showQueuePreview ||
        (enabled && (showQueuePreviewSongCount || showQueuePreviewArtwork)) ||
        showTap || showSwipe || showQueueScroll
}

@UnstableApi
@Composable
private fun ActionBarAppearanceEntries(
    appearance: ActionAppearanceMatches,
    context: Context,
    transparentBackgroundState: MutableState<Boolean>,
    followsTimelineState: MutableState<Boolean>,
    evenlySpacedState: MutableState<Boolean>,
    topPaddingState: MutableState<Boolean>,
    widthPresetState: MutableState<PlayerActionBarWidth>,
    openingModeState: MutableState<PlayerOpeningMode>,
) {
    var transparentBackground by transparentBackgroundState
    val followsTimeline by followsTimelineState
    var evenlySpaced by evenlySpacedState
    var topPadding by topPaddingState
    val widthPreset by widthPresetState
    var openingMode by openingModeState

    if (appearance.showBackground) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("appearance.player_action_bar.action_bar_transparent_background"),
        icon = R.drawable.eye,
        title = stringResource(R.string.settings_player_action_bar_transparent_background_label),
        text = stringResource(R.string.player_action_bar_transparent_background_description),
        isChecked = transparentBackground,
        onCheckedChange = { transparentBackground = it },
    )
    if (appearance.showWidth) OtherValueSelectorSettingsEntry(
        modifier = Modifier.settingsSearchTarget(PlayerActionBarWidthSettingsTarget),
        icon = R.drawable.horizontal_bold_line,
        title = stringResource(R.string.settings_player_action_bar_width_label),
        text = stringResource(R.string.player_action_bar_width_description),
        values = PlayerActionBarWidth.entries + listOf(null),
        selectedValue = widthPreset.takeUnless { followsTimeline },
        onValueSelected = { selection ->
            context.preferences.edit {
                if (selection != null) putEnum(playerActionBarWidthKey, selection)
                putBoolean(playerActionBarFollowsTimelineKey, selection == null)
            }
        },
        valueText = { stringResource(it?.textId ?: R.string.settings_player_action_bar_width_follow_timeline) },
    )
    if (appearance.showSpacing) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("appearance.player_action_bar.actionspacedevenly"),
        icon = R.drawable.horizontal_bold_line,
        title = stringResource(R.string.settings_player_sparse_bottom_action_spacing_label),
        text = stringResource(R.string.player_sparse_bottom_action_spacing_description),
        isChecked = evenlySpaced,
        onCheckedChange = { evenlySpaced = it },
    )
    if (appearance.showOpeningMode) OtherEnumValueSelectorSettingsEntry(
        modifier = Modifier.settingsSearchTarget(PlayerOpeningModeSettingsTarget),
        icon = R.drawable.video,
        title = stringResource(R.string.settings_player_opening_mode_label),
        text = stringResource(
            R.string.settings_description_with_value,
            stringResource(R.string.settings_player_opening_mode_description),
            stringResource(openingMode.textId),
        ),
        selectedValue = openingMode,
        onValueSelected = { openingMode = it },
        valueText = { stringResource(it.textId) },
    )
    if (appearance.showTopPadding) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("appearance.player_behavior_and_visuals.blankspace"),
        icon = R.drawable.space,
        title = stringResource(R.string.settings_lyrics_top_spacing_label),
        text = stringResource(R.string.player_top_spacing_description),
        isChecked = topPadding,
        onCheckedChange = { topPadding = it },
    )
}

@UnstableApi
@Composable
private fun QueuePreviewEntries(
    queue: QueueMatches,
    queuePreviewEnabledState: MutableState<Boolean>,
    queuePreviewArtworkState: MutableState<Boolean>,
    queuePreviewSongCountState: MutableState<SongsNumber>,
) {
    var queuePreviewEnabled by queuePreviewEnabledState
    var queuePreviewArtwork by queuePreviewArtworkState
    var queuePreviewSongCount by queuePreviewSongCountState

    if (queue.showQueuePreview) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("appearance.player_behavior_and_visuals.show_next_songs_in_player"),
        icon = R.drawable.arrow_forward,
        title = stringResource(R.string.settings_player_next_queue_visible_label),
        text = stringResource(R.string.player_show_next_songs_in_player_description),
        isChecked = queuePreviewEnabled,
        onCheckedChange = { queuePreviewEnabled = it },
    )
    SettingsEntryVisibility(visible = queuePreviewEnabled && (queue.showQueuePreviewSongCount || queue.showQueuePreviewArtwork)) {
        Column {
            if (queue.showQueuePreviewSongCount) OtherEnumValueSelectorSettingsEntry(
                modifier = Modifier.padding(start = 25.dp)
                    .settingsSearchTarget("appearance.player_behavior_and_visuals.songs_number_to_show"),
                icon = R.drawable.information,
                title = stringResource(R.string.settings_player_queue_visible_count_label),
                text = stringResource(
                    R.string.settings_description_with_value,
                    stringResource(R.string.player_queue_preview_song_count_description),
                    queuePreviewSongCount.name,
                ),
                selectedValue = queuePreviewSongCount,
                onValueSelected = { queuePreviewSongCount = it },
                valueText = { it.name },
            )
            if (queue.showQueuePreviewArtwork) OtherSwitchSettingEntry(
                modifier = Modifier.padding(start = 25.dp)
                    .settingsSearchTarget("appearance.player_behavior_and_visuals.showalbumcover"),
                icon = R.drawable.album,
                title = stringResource(R.string.settings_player_album_cover_visible_label),
                text = stringResource(R.string.player_queue_preview_artwork_description),
                isChecked = queuePreviewArtwork,
                onCheckedChange = { queuePreviewArtwork = it },
            )
        }
    }
}

@UnstableApi
@Composable
private fun QueueGestureEntries(
    queue: QueueMatches,
    tapQueueState: MutableState<Boolean>,
    swipeUpQueueState: MutableState<Boolean>,
    rememberQueueScrollState: MutableState<Boolean>,
) {
    var tapQueue by tapQueueState
    var swipeUpQueue by swipeUpQueueState
    var rememberQueueScroll by rememberQueueScrollState

    if (queue.showTap) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("appearance.player_action_bar.tapqueue"),
        icon = R.drawable.gesture,
        title = stringResource(R.string.settings_player_queue_tap_to_open_label),
        text = stringResource(R.string.player_action_bar_queue_preview_tap_description),
        isChecked = tapQueue,
        onCheckedChange = { tapQueue = it },
    )
    if (queue.showSwipe) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("appearance.player_action_bar.swipe_up_to_open_the_queue"),
        icon = R.drawable.gesture,
        title = stringResource(R.string.settings_player_queue_swipe_up_label),
        text = stringResource(R.string.player_action_bar_swipe_up_to_open_the_queue_description),
        isChecked = swipeUpQueue,
        onCheckedChange = { swipeUpQueue = it },
    )
    if (queue.showQueueScroll) OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("ui.user_interface.remember_queue_scroll_position"),
        icon = R.drawable.playlist,
        title = stringResource(R.string.settings_player_queue_remember_scroll_label),
        text = stringResource(R.string.settings_player_queue_remember_scroll_description),
        isChecked = rememberQueueScroll,
        onCheckedChange = { rememberQueueScroll = it },
    )
}
