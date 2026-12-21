package app.n_zik.android.feature.settings.components.appearance.cards

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.data.settings.albumCoverRotationKey
import app.n_zik.android.data.settings.animatedGradientKey
import app.n_zik.android.data.settings.blackgradientKey
import app.n_zik.android.data.settings.bottomgradientKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.shakeSensitivityThemeKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.rotatingAlbumCoverKey
import app.n_zik.android.data.settings.textoutlineKey
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.theme.options.ShakeSensitivityTheme
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import androidx.compose.ui.platform.testTag
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.controls.playerBackgroundColorLabel
import app.n_zik.android.feature.settings.components.common.controls.animatedGradientLabel

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun AppearanceColorsCard(search: Search) {
    val context = LocalContext.current
    var blackgradient by rememberPreference(blackgradientKey, false)
    var bottomgradient by rememberPreference(bottomgradientKey, false)
    var textoutline by rememberPreference(textoutlineKey, false)
    var playerBackgroundColors by rememberPreference(
        playerBackgroundColorsKey,
        PlayerBackgroundColors.AnimatedGradient
    )
    var showthumbnail by rememberPreference(showthumbnailKey, true)
    var playerType by rememberPreference(playerTypeKey, PlayerType.Essential)
    var animatedGradient by rememberPreference(
        animatedGradientKey,
        AnimatedGradient.M3EMorphingCover
    )
    var shakeSensitivityTheme by rememberPreference(shakeSensitivityThemeKey, ShakeSensitivityTheme.Disabled)
    var m3eAlwaysShowShapes by rememberPreference(m3eAlwaysShowShapesKey, false)
    var albumCoverRotation by rememberPreference(albumCoverRotationKey, false)
    val searchCtx_0_4 = search.inputValue.isBlank() || stringResource(R.string.settings_player_background_section_title).contains(search.inputValue, true) || stringResource(R.string.settings_player_background_colors_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_gradient_style_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_bottom_black_gradient_label).contains(search.inputValue, true) || stringResource(R.string.player_artwork_rotation).contains(search.inputValue, true) || stringResource(R.string.settings_player_action_bar_gradient_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_text_outline_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_m3e_motion_sensitivity_label).contains(search.inputValue, true) || stringResource(R.string.settings_player_m3e_always_show_shapes_label).contains(search.inputValue, true)
    AnimatedVisibility(
                visible = searchCtx_0_4,
                enter = settingsCardEnter,
                exit = settingsCardExit
            ) {
        SettingsSectionCard(
                    modifier = Modifier.testTag("appearance.card.colors"),
            title = stringResource(R.string.settings_player_background_section_title),
            icon = R.drawable.color_palette,
            content = {
            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_background_colors_label).contains(
                    search.inputValue,
                    true
                )
            )
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_background_colors_label).contains(search.inputValue, true)) {
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_background_style_description), playerBackgroundColorLabel(playerBackgroundColors, context::getString)),
                        modifier = Modifier.settingsSearchTarget("appearance.colors_and_background.background_colors"),
                        icon = R.drawable.droplet,
                        title = stringResource(R.string.settings_player_background_colors_label),
                        selectedValue = playerBackgroundColors,
                        onValueSelected = {
                            if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor &&
                                it != PlayerBackgroundColors.BlurredCoverColor
                            ) showthumbnail = true
                            playerBackgroundColors = it
                        },
                        valueText = { playerBackgroundColorLabel(it, context::getString) }
                    )
                }

            SettingsEntryVisibility(visible = playerBackgroundColors == PlayerBackgroundColors.AnimatedGradient) {
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_gradient_style_label).contains(
                        search.inputValue,
                        true
                    )
                )
                    if (search.inputValue.isBlank() || stringResource(R.string.settings_player_gradient_style_label).contains(search.inputValue, true)) {
                        OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_background_animation_description), animatedGradientLabel(animatedGradient, context::getString)),
                        icon = R.drawable.color_palette,
                            title = stringResource(R.string.settings_player_gradient_style_label),
                            selectedValue = animatedGradient,
                            onValueSelected = {
                                animatedGradient = it
                            },
                            valueText = { animatedGradientLabel(it, context::getString) },
                            modifier = (Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.AnimatedGradient) 25.dp else 0.dp)).settingsSearchTarget("appearance.colors_and_background.gradienttype")
                        )
                    }
            }

            val isM3E = animatedGradient == AnimatedGradient.M3EMorphingTheme || animatedGradient == AnimatedGradient.M3EMorphingCover
            SettingsEntryVisibility(visible = playerBackgroundColors == PlayerBackgroundColors.AnimatedGradient && isM3E) {
                Column {
                    if (search.inputValue.isBlank() || stringResource(R.string.settings_player_m3e_motion_sensitivity_label).contains(search.inputValue, true)) {
                        OtherEnumValueSelectorSettingsEntry(
                            text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_background_shake_sensitivity_description), shakeSensitivityTheme.text),
                            icon = R.drawable.shake_gesture,
                            title = stringResource(R.string.settings_player_m3e_motion_sensitivity_label),
                            selectedValue = shakeSensitivityTheme,
                            onValueSelected = { shakeSensitivityTheme = it },
                            valueText = { it.text },
                            modifier = (Modifier.padding(start = 25.dp)).settingsSearchTarget("appearance.colors_and_background.shake_sensitivity_theme")
                        )
                    }
                    if (search.inputValue.isBlank() || stringResource(R.string.settings_player_m3e_always_show_shapes_label).contains(search.inputValue, true)) {
                        OtherSwitchSettingEntry(
                            icon = R.drawable.color_palette,
                            title = stringResource(R.string.settings_player_m3e_always_show_shapes_label),
                            text = stringResource(R.string.settings_player_m3e_always_show_shapes_description),
                            isChecked = m3eAlwaysShowShapes,
                            onCheckedChange = { m3eAlwaysShowShapes = it },
                            modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.colors_and_background.m3e_always_show_shapes"),
                        )
                    }
                }
            }
            var isRotatingCoverEnabled by rememberPreference( rotatingAlbumCoverKey, false )
            SettingsEntryVisibility(visible = playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) {
                if ( search.inputValue.isBlank() || stringResource( R.string.settings_player_rotating_artwork_title ).contains(search.inputValue, true) )
                    if (search.inputValue.isBlank() || stringResource( R.string.settings_player_rotating_artwork_title ).contains(search.inputValue, true)) {
                        OtherSwitchSettingEntry(
                        icon = R.drawable.sync,
                            title = stringResource( R.string.settings_player_rotating_artwork_title ),
                            text = stringResource(R.string.player_background_rotating_cover_description),
                            isChecked = isRotatingCoverEnabled,
                            onCheckedChange = { isRotatingCoverEnabled = it },
                            modifier = (Modifier.padding( start = 25.dp )).settingsSearchTarget("appearance.colors_and_background.rotating_cover_title")
                        )
                    }
            }


            SettingsEntryVisibility(
                visible = playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient ||
                    playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient,
            ) {
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_bottom_black_gradient_label).contains(
                        search.inputValue,
                        true
                    )
                )
                    if (search.inputValue.isBlank() || stringResource(R.string.settings_player_bottom_black_gradient_label).contains(search.inputValue, true)) {
                        OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.colors_and_background.blackgradient"),
                        icon = R.drawable.drop_half_fill,
                            title = stringResource(R.string.settings_player_bottom_black_gradient_label),
                            text = stringResource(R.string.player_background_dark_gradient_description),
                            isChecked = blackgradient,
                            onCheckedChange = { blackgradient = it }
                        )
                    }
            }

            SettingsEntryVisibility(
                visible = playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor && playerType == PlayerType.Modern,
            ) {
                if (search.inputValue.isBlank() || stringResource(R.string.player_artwork_rotation).contains(
                        search.inputValue,
                        true
                    )
                )
                    if (search.inputValue.isBlank() || stringResource(R.string.player_artwork_rotation).contains(search.inputValue, true)) {
                        OtherSwitchSettingEntry(
                        icon = R.drawable.sync,
                            title = stringResource(R.string.player_artwork_rotation),
                            text = stringResource(R.string.player_background_artwork_rotation_description),
                            isChecked = albumCoverRotation,
                            onCheckedChange = { albumCoverRotation = it },
                            modifier = (Modifier
                                .padding(start = 25.dp)).settingsSearchTarget("appearance.colors_and_background.albumCoverRotation")
                        )
                    }
            }

            SettingsEntryVisibility(visible = playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) {
                if (search.inputValue.isBlank() || stringResource(R.string.settings_player_action_bar_gradient_label).contains(
                        search.inputValue,
                        true
                    )
                )
                    if (search.inputValue.isBlank() || stringResource(R.string.settings_player_action_bar_gradient_label).contains(search.inputValue, true)) {
                        OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.colors_and_background.bottomgradient"),
                        icon = R.drawable.droplet,
                            title = stringResource(R.string.settings_player_action_bar_gradient_label),
                            text = stringResource(R.string.player_background_action_bar_gradient_description),
                            isChecked = bottomgradient,
                            onCheckedChange = { bottomgradient = it }
                        )
                    }
            }

            if (search.inputValue.isBlank() || stringResource(R.string.settings_player_text_outline_label).contains(
                  search.inputValue,
                  true
                  )
             )
                 if (search.inputValue.isBlank() || stringResource(R.string.settings_player_text_outline_label).contains(search.inputValue, true)) {
                     OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("appearance.colors_and_background.textoutline"),
                        icon = R.drawable.text,
                         title = stringResource(R.string.settings_player_text_outline_label),
                         text = stringResource(R.string.player_background_text_outline_description),
                         isChecked = textoutline,
                         onCheckedChange = { textoutline = it }
                     )
                 }


            }
        )
            }
}
