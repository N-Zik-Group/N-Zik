package app.n_zik.android.components.menu.visualizer

import app.n_zik.android.components.ui.LeadingIconBadge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.ui.toggles.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import app.n_zik.android.components.menu.AnimatedMenuContent
import app.n_zik.android.components.menu.animatedMenuItem
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.draw.scale
import app.n_zik.android.core.utils.Toaster
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.enums.MenuStyle
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.tab.toolbar.Menu
import app.n_zik.android.components.dialog.common.DialogColorPicker
import app.n_zik.android.components.dialog.common.ValueSelectorDialog
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.menuToggleSemantics
import app.n_zik.android.components.menu.menuToggleClick
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.components.ui.sliders.SliderControl
import app.n_zik.android.ui.components.themed.TitleMiniSection
import app.n_zik.android.utils.blackBackgroundForVisThumbnailKey
import app.n_zik.android.utils.defaultVisualizerCoverDimmingOpacity
import app.n_zik.android.utils.visualizerCoverDimmingOpacityKey
import app.n_zik.android.utils.currentVisualizerKey
import app.n_zik.android.utils.menuStyleKey
import app.n_zik.android.utils.visualizerWhiteColorOptionKey
import app.n_zik.android.utils.visualizerCustomColorKey
import enums.VisualizerWhiteColorOption
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.showVisualizerButtonsKey
import app.n_zik.android.utils.showVisualizerStateKey
import app.n_zik.android.utils.showvisthumbnailKey
import app.n_zik.android.utils.visualizerLineThicknessKey
import app.n_zik.android.utils.visualizerLineThicknessRange
import app.n_zik.android.utils.visualizerSupportsLineThickness
import app.n_zik.android.R
import app.n_zik.android.components.ui.iconBadgeBackground
import app.n_zik.android.colorPalette
import app.n_zik.android.components.settings.common.SliderSettingsEntry
import app.n_zik.android.components.settings.common.CoverDimmingSlider
import app.n_zik.android.uiRoundnessShape
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.GridItemSpan

@UnstableApi
class VisualizerSettingsMenu private constructor(
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
) : Menu {

    companion object {
        @Composable
        operator fun invoke(): VisualizerSettingsMenu =
            VisualizerSettingsMenu(
                menuState = LocalMenuState.current,
                styleState = rememberPreference(menuStyleKey, MenuStyle.List)
            )
    }

    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() { /* Handled in MenuComponent */ }

    @Composable
    override fun GridMenu() { /* Handled in MenuComponent */ }

    @Composable
    override fun MenuComponent() {
        var showvisthumbnail by rememberPreference(showvisthumbnailKey, true)
        var blackBackgroundForVisThumbnail by rememberPreference(blackBackgroundForVisThumbnailKey, true)
        var coverDimmingOpacity by rememberPreference(visualizerCoverDimmingOpacityKey, defaultVisualizerCoverDimmingOpacity)
        var showVisualizerButtons by rememberPreference(showVisualizerButtonsKey, true)
        var showVisualizerStateKeyPref by rememberPreference(showVisualizerStateKey, false)
        
        var visualizerLineThickness by rememberPreference(visualizerLineThicknessKey, 6f)
        var currentVisualizer by rememberPreference(currentVisualizerKey, 0)
        
        var visualizerWhiteColorOption by rememberPreference(visualizerWhiteColorOptionKey, VisualizerWhiteColorOption.White)
        var visualizerCustomColor by rememberPreference(visualizerCustomColorKey, android.graphics.Color.WHITE)
        var isShowingCustomColorPicker by remember { mutableStateOf(false) }

        DialogPresence(visible = isShowingCustomColorPicker) {
            val customColorString = stringResource(R.string.common_color_custom)
            DialogColorPicker(onDismiss = { isShowingCustomColorPicker = false }, initialColor = Color(visualizerCustomColor)) {
                visualizerCustomColor = it.toArgb()
                isShowingCustomColorPicker = false
                Toaster.n(R.string.settings_theme_color_applied_format, customColorString)
            }
        }

        @Composable
        fun dimmingSlider() {
            CoverDimmingSlider(
                title = stringResource(R.string.visualizer_cover_dimming_opacity),
                opacity = coverDimmingOpacity,
                defaultOpacity = defaultVisualizerCoverDimmingOpacity,
                onOpacityChange = { coverDimmingOpacity = it },
                onSlideComplete = Toaster::done,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        @Composable
        fun settingsContent() {
            // Colors Option
            EnumSettingEntry(
                title = stringResource(R.string.visualizer_color_source),
                icon = R.drawable.color_palette,
                selectedValue = visualizerWhiteColorOption,
                values = VisualizerWhiteColorOption.entries.toList(),
                valueText = { value ->
                    stringResource(when(value) { 
                        VisualizerWhiteColorOption.White -> R.string.common_color_white
                        VisualizerWhiteColorOption.Theme -> R.string.common_color_source_theme
                        VisualizerWhiteColorOption.Cover -> R.string.common_color_source_artwork
                        VisualizerWhiteColorOption.Custom -> R.string.common_color_custom
                    })
                },
                onValueSelected = { visualizerWhiteColorOption = it }
            )
            
            AnimatedMenuContent(visible = visualizerWhiteColorOption == VisualizerWhiteColorOption.Custom) {
                ListMenu.Entry(
                    text = stringResource(R.string.common_color_custom),
                    icon = { SettingIcon(R.drawable.color_palette) },
                    onClick = { isShowingCustomColorPicker = true },
                    trailingContent = {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(uiRoundnessShape())
                                .background(Color(visualizerCustomColor))
                                .border(BorderStroke(1.dp, colorPalette().textSecondary.copy(alpha = 0.3f)), uiRoundnessShape())
                        )
                    }
                )
            }

            // Save Visualizer State
            ToggleSettingEntry(
                title = stringResource(R.string.settings_visualizer_remember_state_label),
                icon = R.drawable.bookmark,
                isChecked = showVisualizerStateKeyPref,
                onCheckedChange = { showVisualizerStateKeyPref = it }
            )
            
            // Show Thumbnail
            ToggleSettingEntry(
                title = stringResource(R.string.settings_visualizer_artwork_visible_label),
                icon = R.drawable.equalizer,
                isChecked = showvisthumbnail,
                onCheckedChange = { showvisthumbnail = it }
            )

            ToggleSettingEntry(
                title = stringResource(R.string.visualizer_dark_background_title),
                icon = R.drawable.images_sharp,
                isChecked = blackBackgroundForVisThumbnail,
                onCheckedChange = { blackBackgroundForVisThumbnail = it }
            )
            AnimatedMenuContent(visible = blackBackgroundForVisThumbnail) { dimmingSlider() }

            // Auto-hide buttons
            ToggleSettingEntry(
                title = stringResource(R.string.visualizer_auto_hide_buttons_title),
                icon = R.drawable.menu,
                isChecked = showVisualizerButtons,
                onCheckedChange = { showVisualizerButtons = it }
            )
            
            // Line thickness slider
            Spacer(modifier = Modifier.height(8.dp))
            SliderSettingsEntry(
                title = stringResource(R.string.visualizer_line_thickness),
                text = "",
                icon = R.drawable.sound_effect,
                state = visualizerLineThickness,
                onSlide = { visualizerLineThickness = kotlin.math.round(it) },
                onSlideComplete = Toaster::done,
                toDisplay = { "${it.toInt()}" },
                range = visualizerLineThicknessRange,
                stepSize = 0f,
                defaultValue = 6f,
                drawValuePoints = true,
                isEnabled = visualizerSupportsLineThickness(currentVisualizer),
                isIntegerOnly = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        fun LazyGridScope.settingsGridContent() {
            animatedMenuItem(R.string.visualizer_color_source) {
                EnumSettingEntry(
                    title = stringResource(R.string.visualizer_color_source),
                    icon = R.drawable.color_palette,
                    selectedValue = visualizerWhiteColorOption,
                    values = VisualizerWhiteColorOption.entries.toList(),
                    valueText = { value ->
                        stringResource(when(value) { 
                            VisualizerWhiteColorOption.White -> R.string.common_color_white
                            VisualizerWhiteColorOption.Theme -> R.string.common_color_source_theme
                            VisualizerWhiteColorOption.Cover -> R.string.common_color_source_artwork
                            VisualizerWhiteColorOption.Custom -> R.string.common_color_custom
                        })
                    },
                    onValueSelected = { visualizerWhiteColorOption = it }
                )
            }
            
            if (visualizerWhiteColorOption == VisualizerWhiteColorOption.Custom) {
                animatedMenuItem(R.string.common_color_custom) {
                    GridMenu.Entry(
                        text = stringResource(R.string.common_color_custom),
                        icon = { SettingIcon(R.drawable.color_palette) },
                        iconHasOwnBackground = true,
                        onClick = { isShowingCustomColorPicker = true },
                        trailingContent = {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(uiRoundnessShape())
                                    .background(Color(visualizerCustomColor))
                                    .border(BorderStroke(1.dp, colorPalette().textSecondary.copy(alpha = 0.3f)), uiRoundnessShape())
                            )
                        }
                    )
                }
            }

            animatedMenuItem(R.string.settings_visualizer_remember_state_label) {
                ToggleSettingEntry(
                    title = stringResource(R.string.settings_visualizer_remember_state_label),
                    icon = R.drawable.bookmark,
                    isChecked = showVisualizerStateKeyPref,
                    onCheckedChange = { showVisualizerStateKeyPref = it }
                )
            }
            
            animatedMenuItem(R.string.settings_visualizer_artwork_visible_label) {
                ToggleSettingEntry(
                    title = stringResource(R.string.settings_visualizer_artwork_visible_label),
                    icon = R.drawable.equalizer,
                    isChecked = showvisthumbnail,
                    onCheckedChange = { showvisthumbnail = it }
                )
            }

            animatedMenuItem(R.string.visualizer_dark_background_title) {
                ToggleSettingEntry(
                    title = stringResource(R.string.visualizer_dark_background_title),
                    icon = R.drawable.images_sharp,
                    isChecked = blackBackgroundForVisThumbnail,
                    onCheckedChange = { blackBackgroundForVisThumbnail = it }
                )
            }
            if (blackBackgroundForVisThumbnail) {
                animatedMenuItem(R.string.visualizer_cover_dimming_opacity, fullWidth = true) { dimmingSlider() }
            }

            animatedMenuItem(R.string.visualizer_auto_hide_buttons_title) {
                ToggleSettingEntry(
                    title = stringResource(R.string.visualizer_auto_hide_buttons_title),
                    icon = R.drawable.menu,
                    isChecked = showVisualizerButtons,
                    onCheckedChange = { showVisualizerButtons = it }
                )
            }
            
            animatedMenuItem(R.string.visualizer_line_thickness, fullWidth = true) {
                SliderSettingsEntry(
                    title = stringResource(R.string.visualizer_line_thickness),
                    text = "",
                    icon = R.drawable.sound_effect,
                    state = visualizerLineThickness,
                    onSlide = { visualizerLineThickness = kotlin.math.round(it) },
                    onSlideComplete = Toaster::done,
                    toDisplay = { "${it.toInt()}" },
                    range = visualizerLineThicknessRange,
                    stepSize = 0f,
                    defaultValue = 6f,
                    drawValuePoints = true,
                    isEnabled = visualizerSupportsLineThickness(currentVisualizer),
                    isIntegerOnly = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            
            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        if (menuStyle == MenuStyle.List) {
            ListMenu.Menu(title = stringResource(R.string.visualizer_title)) {
                settingsContent()
                Spacer(modifier = Modifier.navigationBarsPadding())
            }
        } else {
            GridMenu.Menu(title = stringResource(R.string.visualizer_title)) {
                settingsGridContent()
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Spacer(modifier = Modifier.navigationBarsPadding())
                }
            }
        }
    }


    // Helper composables

    @Composable
    private fun SettingIcon(icon: Int) = LeadingIconBadge(icon, contentDescription = null)

    @Composable
    private fun ToggleSettingEntry(
        title: String,
        icon: Int,
        isChecked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
        subtitle: String? = null
    ) {
        val toggle = menuToggleClick(title, isChecked, onCheckedChange)
        if (menuStyle == MenuStyle.List) {
            ListMenu.Entry(
                text = title,
                icon = { SettingIcon(icon) },
                subtitle = subtitle,
                modifier = Modifier.menuToggleSemantics(isChecked),
                onClick = toggle,
                trailingContent = {
                    Switch(
                        checked = isChecked,
                        onCheckedChange = null,
                        modifier = Modifier.scale(0.8f),
                        checkedThumbColor = colorPalette().textSecondary,
                        checkedTrackColor = colorPalette().accent.copy(alpha = 0.3f),
                        uncheckedThumbColor = colorPalette().textSecondary,
                        uncheckedTrackColor = colorPalette().textSecondary.copy(alpha = 0.3f)
                    )
                }
            )
        } else {
            GridMenu.Entry(
                text = title,
                icon = { SettingIcon(icon) },
                iconHasOwnBackground = true,
                subtitle = subtitle,
                modifier = Modifier.menuToggleSemantics(isChecked),
                onClick = toggle,
                trailingContent = {
                    Switch(
                        checked = isChecked,
                        onCheckedChange = null,
                        modifier = Modifier.scale(0.8f),
                        checkedThumbColor = colorPalette().textSecondary,
                        checkedTrackColor = colorPalette().accent.copy(alpha = 0.3f),
                        uncheckedThumbColor = colorPalette().textSecondary,
                        uncheckedTrackColor = colorPalette().textSecondary.copy(alpha = 0.3f)
                    )
                }
            )
        }
    }

    @Composable
    private inline fun <reified T : Enum<T>> EnumSettingEntry(
        title: String,
        icon: Int,
        selectedValue: T,
        values: List<T>,
        noinline valueText: @Composable (T) -> String,
        noinline onValueSelected: (T) -> Unit,
        noinline trailingContent: @Composable () -> Unit = {
            Icon(
                painter = painterResource(R.drawable.chevron_forward),
                tint = colorPalette().textSecondary,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
        }
    ) {
        var isShowingDialog by remember { mutableStateOf(false) }

        DialogPresence(visible = isShowingDialog) {
            ValueSelectorDialog(
                onDismiss = { isShowingDialog = false },
                title = title,
                selectedValue = selectedValue,
                values = values,
                onValueSelected = {
                    onValueSelected(it)
                    if (it != selectedValue) Toaster.done()
                    isShowingDialog = false
                },
                valueText = valueText
            )
        }

        if (menuStyle == MenuStyle.List) {
            ListMenu.Entry(
                text = title,
                icon = { SettingIcon(icon) },
                subtitle = valueText(selectedValue),
                onClick = { isShowingDialog = true },
                trailingContent = trailingContent
            )
        } else {
            GridMenu.Entry(
                text = title,
                icon = { SettingIcon(icon) },
                iconHasOwnBackground = true,
                subtitle = valueText(selectedValue),
                onClick = { isShowingDialog = true },
                trailingContent = trailingContent
            )
        }
    }
}
