package app.n_zik.android.feature.settings.components.appearance.cards

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.data.settings.albumCoverRotationKey
import app.n_zik.android.data.settings.animatedGradientKey
import app.n_zik.android.data.settings.blackgradientKey
import app.n_zik.android.data.settings.bottomgradientKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.rotatingAlbumCoverKey
import app.n_zik.android.data.settings.shakeSensitivityThemeKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.textoutlineKey
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.design.theme.options.ShakeSensitivityTheme
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.animatedGradientLabel
import app.n_zik.android.feature.settings.components.common.controls.playerBackgroundColorLabel
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

private val BackgroundLabels = intArrayOf(
    R.string.settings_player_background_section_title,
    R.string.settings_player_background_colors_label,
    R.string.settings_player_gradient_style_label,
    R.string.settings_player_bottom_black_gradient_label,
    R.string.player_artwork_rotation,
    R.string.settings_player_action_bar_gradient_label,
    R.string.settings_player_text_outline_label,
    R.string.settings_player_m3e_motion_sensitivity_label,
    R.string.settings_player_m3e_always_show_shapes_label,
)

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun AppearanceColorsCard(search: Search) {
    val context = LocalContext.current
    val blackgradientState = rememberPreference(blackgradientKey, false)
    val bottomgradientState = rememberPreference(bottomgradientKey, false)
    val textoutlineState = rememberPreference(textoutlineKey, false)
    val playerBackgroundColorsState = rememberPreference(
        playerBackgroundColorsKey,
        PlayerBackgroundColors.AnimatedGradient
    )
    val showthumbnailState = rememberPreference(showthumbnailKey, true)
    val playerTypeState = rememberPreference(playerTypeKey, PlayerType.Essential)
    val animatedGradientState = rememberPreference(
        animatedGradientKey,
        AnimatedGradient.M3EMorphingCover
    )
    val shakeSensitivityThemeState = rememberPreference(shakeSensitivityThemeKey, ShakeSensitivityTheme.Disabled)
    val m3eAlwaysShowShapesState = rememberPreference(m3eAlwaysShowShapesKey, false)
    val albumCoverRotationState = rememberPreference(albumCoverRotationKey, false)
    val matchesBackground = search.matchesSetting(BackgroundLabels)
    AnimatedVisibility(
        visible = matchesBackground,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("appearance.card.colors"),
            title = stringResource(R.string.settings_player_background_section_title),
            icon = R.drawable.color_palette,
            content = {
                BackgroundStyleEntries(
                    search = search,
                    context = context,
                    showthumbnailState = showthumbnailState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                    animatedGradientState = animatedGradientState,
                )
                MorphingGradientEntries(
                    search = search,
                    m3eAlwaysShowShapesState = m3eAlwaysShowShapesState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                    animatedGradientState = animatedGradientState,
                    shakeSensitivityThemeState = shakeSensitivityThemeState,
                )
                ArtworkBackgroundEntries(
                    search = search,
                    blackgradientState = blackgradientState,
                    albumCoverRotationState = albumCoverRotationState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                    playerTypeState = playerTypeState,
                )
                BackgroundContrastEntries(
                    search = search,
                    bottomgradientState = bottomgradientState,
                    textoutlineState = textoutlineState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                )
            }
        )
    }
}

@UnstableApi
@Composable
private fun BackgroundStyleEntries(
    search: Search,
    context: Context,
    showthumbnailState: MutableState<Boolean>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
    animatedGradientState: MutableState<AnimatedGradient>,
) {
    var showthumbnail by showthumbnailState
    var playerBackgroundColors by playerBackgroundColorsState
    var animatedGradient by animatedGradientState

    if (search.matchesSetting(R.string.settings_player_background_colors_label)) {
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
        if (search.matchesSetting(R.string.settings_player_gradient_style_label)) {
            OtherEnumValueSelectorSettingsEntry(
            text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_background_animation_description), animatedGradientLabel(animatedGradient, context::getString)),
            icon = R.drawable.color_palette,
                title = stringResource(R.string.settings_player_gradient_style_label),
                selectedValue = animatedGradient,
                onValueSelected = {
                    animatedGradient = it
                },
                valueText = { animatedGradientLabel(it, context::getString) },
                modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.AnimatedGradient) 25.dp else 0.dp).settingsSearchTarget("appearance.colors_and_background.gradienttype")
            )
        }
    }
}

@UnstableApi
@Composable
private fun MorphingGradientEntries(
    search: Search,
    m3eAlwaysShowShapesState: MutableState<Boolean>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
    animatedGradientState: MutableState<AnimatedGradient>,
    shakeSensitivityThemeState: MutableState<ShakeSensitivityTheme>,
) {
    var m3eAlwaysShowShapes by m3eAlwaysShowShapesState
    val playerBackgroundColors by playerBackgroundColorsState
    val animatedGradient by animatedGradientState
    var shakeSensitivityTheme by shakeSensitivityThemeState

    val isM3E = animatedGradient == AnimatedGradient.M3EMorphingTheme || animatedGradient == AnimatedGradient.M3EMorphingCover
    SettingsEntryVisibility(visible = playerBackgroundColors == PlayerBackgroundColors.AnimatedGradient && isM3E) {
        Column {
            if (search.matchesSetting(R.string.settings_player_m3e_motion_sensitivity_label)) {
                OtherEnumValueSelectorSettingsEntry(
                    text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_background_shake_sensitivity_description), shakeSensitivityTheme.text),
                    icon = R.drawable.shake_gesture,
                    title = stringResource(R.string.settings_player_m3e_motion_sensitivity_label),
                    selectedValue = shakeSensitivityTheme,
                    onValueSelected = { shakeSensitivityTheme = it },
                    valueText = { it.text },
                    modifier = Modifier.padding(start = 25.dp).settingsSearchTarget("appearance.colors_and_background.shake_sensitivity_theme")
                )
            }
            if (search.matchesSetting(R.string.settings_player_m3e_always_show_shapes_label)) {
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
}

@UnstableApi
@Composable
private fun ArtworkBackgroundEntries(
    search: Search,
    blackgradientState: MutableState<Boolean>,
    albumCoverRotationState: MutableState<Boolean>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
    playerTypeState: MutableState<PlayerType>,
) {
    var blackgradient by blackgradientState
    var albumCoverRotation by albumCoverRotationState
    val playerBackgroundColors by playerBackgroundColorsState
    val playerType by playerTypeState

    var isRotatingCoverEnabled by rememberPreference( rotatingAlbumCoverKey, false )
    SettingsEntryVisibility(visible = playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) {
        if (search.matchesSetting(R.string.settings_player_rotating_artwork_title)) {
            OtherSwitchSettingEntry(
            icon = R.drawable.sync,
                title = stringResource( R.string.settings_player_rotating_artwork_title ),
                text = stringResource(R.string.player_background_rotating_cover_description),
                isChecked = isRotatingCoverEnabled,
                onCheckedChange = { isRotatingCoverEnabled = it },
                modifier = Modifier.padding( start = 25.dp ).settingsSearchTarget("appearance.colors_and_background.rotating_cover_title")
            )
        }
    }

    SettingsEntryVisibility(
        visible = playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient ||
            playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient,
    ) {
        if (search.matchesSetting(R.string.settings_player_bottom_black_gradient_label)) {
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
        if (search.matchesSetting(R.string.player_artwork_rotation)) {
            OtherSwitchSettingEntry(
            icon = R.drawable.sync,
                title = stringResource(R.string.player_artwork_rotation),
                text = stringResource(R.string.player_background_artwork_rotation_description),
                isChecked = albumCoverRotation,
                onCheckedChange = { albumCoverRotation = it },
                modifier = Modifier
                    .padding(start = 25.dp).settingsSearchTarget("appearance.colors_and_background.albumCoverRotation")
            )
        }
    }
}

@UnstableApi
@Composable
private fun BackgroundContrastEntries(
    search: Search,
    bottomgradientState: MutableState<Boolean>,
    textoutlineState: MutableState<Boolean>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
) {
    var bottomgradient by bottomgradientState
    var textoutline by textoutlineState
    val playerBackgroundColors by playerBackgroundColorsState

    SettingsEntryVisibility(visible = playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) {
        if (search.matchesSetting(R.string.settings_player_action_bar_gradient_label)) {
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

     if (search.matchesSetting(R.string.settings_player_text_outline_label)) {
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
