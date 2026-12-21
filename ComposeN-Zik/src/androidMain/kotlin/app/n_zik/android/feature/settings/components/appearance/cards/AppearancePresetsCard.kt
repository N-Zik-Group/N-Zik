package app.n_zik.android.feature.settings.components.appearance.cards

import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerControlsType
import app.n_zik.android.feature.player.options.PlayerInfoType
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.options.QueueType
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerControlsTypeKey
import app.n_zik.android.data.settings.playerInfoShowIconsKey
import app.n_zik.android.data.settings.playerInfoTypeKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.queueTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.thumbnailTypeKey
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import androidx.compose.ui.platform.testTag
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun AppearancePresetsCard(search: Search) {
    var playerBackgroundColors by rememberPreference(
        playerBackgroundColorsKey,
        PlayerBackgroundColors.AnimatedGradient
    )
    var playerControlsType by rememberPreference(playerControlsTypeKey, PlayerControlsType.Essential)
    var playerInfoType by rememberPreference(playerInfoTypeKey, PlayerInfoType.Modern)
    var thumbnailType by rememberPreference(thumbnailTypeKey, ThumbnailType.Modern)
    var playerType by rememberPreference(playerTypeKey, PlayerType.Essential)
    var queueType by rememberPreference(queueTypeKey, QueueType.Modern)
    var playerInfoShowIcons by rememberPreference(playerInfoShowIconsKey, true)
    val searchCtx_0_1 = search.inputValue.isBlank() || stringResource(R.string.player_presets_and_layout).contains(search.inputValue, true) || stringResource(R.string.player_type).contains(search.inputValue, true) || stringResource(R.string.settings_player_queue_style_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_artwork_style_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_header_style_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_header_album_artist_description).contains(search.inputValue, true) || stringResource(R.string.settings_player_header_icons_visible_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_controls_style_label).contains(search.inputValue, true)
    AnimatedVisibility(
                visible = searchCtx_0_1,
                enter = settingsCardEnter,
                exit = settingsCardExit
            ) {
                SettingsSectionCard(
                    modifier = Modifier.testTag("appearance.card.presets"),
                    title = stringResource(R.string.player_presets_and_layout),
                    icon = R.drawable.images_sharp,
                    content = {

            if (search.inputValue.isBlank() || stringResource(R.string.player_type).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.player_type).contains(search.inputValue, true)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_layout_player_style_description), playerType.text),
                        modifier = Modifier.settingsSearchTarget("appearance.player_presets_and_layout.playertype"),
                        icon = R.drawable.play,
                        title = stringResource(R.string.player_type),
                        selectedValue = playerType,
                        onValueSelected = {
                            playerType = it
                        },
                        valueText = { it.text },
                    )
                }

            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_queue_style_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_queue_style_label).contains(search.inputValue, true)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_layout_queue_style_description), queueType.text),
                        modifier = Modifier.settingsSearchTarget("appearance.player_presets_and_layout.queuetype"),
                        icon = R.drawable.sort_grid,
                        title = stringResource(R.string.settings_player_queue_style_label),
                        selectedValue = queueType,
                        onValueSelected = {
                            queueType = it
                        },
                        valueText = { it.text },
                    )
                }

            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_artwork_style_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_artwork_style_label).contains(search.inputValue, true)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_layout_artwork_style_description), thumbnailType.text),
                        icon = R.drawable.cd,
                        title = stringResource(R.string.settings_player_artwork_style_label),
                        selectedValue = thumbnailType,
                        onValueSelected = {
                            thumbnailType = it
                        },
                        valueText = { it.text },
                        modifier = (Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 25.dp else 0.dp)).settingsSearchTarget("appearance.player_presets_and_layout.thumbnailtype")
                    )
                }

            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_header_style_label).contains(
                    search.inputValue,
                    true
                )
            ) {
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_header_style_label).contains(search.inputValue, true)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_layout_information_style_description), playerInfoType.text),
                        modifier = Modifier.settingsSearchTarget("appearance.player_presets_and_layout.pinfo_type"),
                        icon = R.drawable.information,
                        title = stringResource(R.string.settings_player_header_style_label),
                        selectedValue = playerInfoType,
                        onValueSelected = {
                            playerInfoType = it
                        },
                        valueText = { it.text },
                    )
                }
                SettingsDescription(text = stringResource(R.string.settings_player_header_album_artist_description))

                SettingsEntryVisibility(visible = playerInfoType == PlayerInfoType.Modern) {
                    Column {
                        if (search.inputValue.isBlank() || stringResource(R.string.settings_player_header_icons_visible_label).contains(
                                search.inputValue,
                                true
                            )
                        )
                            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_header_icons_visible_label).contains(search.inputValue, true)) {
                                OtherSwitchSettingEntry(
                        icon = R.drawable.information,
                                    title = stringResource(R.string.settings_player_header_icons_visible_label),
                                    text = stringResource(R.string.player_layout_information_icons_description),
                                    isChecked = playerInfoShowIcons,
                                    onCheckedChange = { playerInfoShowIcons = it },
                                    modifier = (Modifier
                                        .padding(start = 25.dp)).settingsSearchTarget("appearance.player_presets_and_layout.pinfo_show_icons")
                                )
                            }
                    }
                }

            }

            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_controls_style_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_controls_style_label).contains(search.inputValue, true)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_layout_controls_style_description), playerControlsType.text),
                        modifier = Modifier.settingsSearchTarget("appearance.player_presets_and_layout.pcontrols_type"),
                        icon = R.drawable.burger,
                        title = stringResource(R.string.settings_player_controls_style_label),
                        selectedValue = playerControlsType,
                        onValueSelected = {
                            playerControlsType = it
                        },
                        valueText = { it.text }
                    )
                }




            }
        )
            }
}
