// Effect controls adapted from Square GlassSettings (Convx Project, GPL-3.0); see NOTICE-square.txt.

package app.n_zik.android.feature.settings.components.ui.glass

import kotlin.math.roundToInt

import android.graphics.Color as AndroidColor
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.core.formatting.percentLabel
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.DialogColorPicker
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassTintSource
import app.n_zik.android.design.glass.policy.glassProfileDefaults
import app.n_zik.android.design.glass.policy.glassTint
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SliderSettingsEntry
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageDescription
import app.n_zik.android.feature.settings.components.common.navigation.SettingsPageTitle
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

@Composable
internal fun GlassSettingsHeading(config: GlassSettings, pinPreview: Boolean) {
    Column {
        SettingsPageTitle(stringResource(R.string.glass_effect_title), R.drawable.droplet, showBetaBadge = true)
        SettingsPageDescription(stringResource(R.string.glass_effect_summary))
        if (!pinPreview) GlassPreview(config)
    }
}

@Composable
internal fun TintRow(config: GlassSettings, onTint: (GlassTintSource) -> Unit, onColor: (Int) -> Unit, onStrength: (Float) -> Unit) {
    val sources = remember { availableGlassTintSources() }
    // Preserve a restored system choice for supported devices while reflecting its untinted fallback here.
    val selectedSource = config.source.takeIf { it in sources } ?: GlassTintSource.None
    val chosen = glassTint(config)
    var showColorPicker by remember(config.source) { mutableStateOf(false) }
    val customColor = Color(config.customColor)
    OtherEnumValueSelectorSettingsEntry(
        title = stringResource(R.string.glass_effect_tint_source),
        icon = R.drawable.color_palette,
        selectedValue = selectedSource,
        onValueSelected = onTint,
        values = sources,
        modifier = Modifier.testTag("settings.glass.tintSource").settingsSearchTarget("glass.tintSource"),
        valueText = { value -> stringResource(value.labelRes()) },
    )
    SettingsEntryVisibility(visible = selectedSource == GlassTintSource.Custom) {
        val hsv = remember(customColor) { FloatArray(3).also { AndroidColor.colorToHSV(config.customColor, it) } }
        val defaultHue = remember(config.quality) {
            FloatArray(3).also { AndroidColor.colorToHSV(glassProfileDefaults(config.quality).customColor, it) }[0]
        }
        OtherSettingsEntry(
            title = stringResource(R.string.glass_effect_custom_color),
            text = "",
            icon = R.drawable.color_palette,
            modifier = Modifier.testTag("settings.glass.tint").settingsSearchTarget("glass.tint"),
            onClick = { showColorPicker = true },
            trailingContent = {
                Box(Modifier.size(24.dp).clip(uiRoundnessShape()).background(customColor))
            },
        )
        DialogPresence(visible = showColorPicker) {
            DialogColorPicker(onDismiss = { showColorPicker = false }, initialColor = customColor) {
                onColor(it.toArgb())
                showColorPicker = false
            }
        }
        SliderSettingsEntry(
            title = stringResource(R.string.glass_effect_tint), text = "", state = hsv[0], range = 0f..360f,
            stepSize = 0f, defaultValue = defaultHue, icon = R.drawable.color_palette, inputValueText = Float::toString,
            toDisplay = { stringResource(R.string.glass_effect_hue, it.roundToInt()) },
            onSlide = { onColor(Color.hsv(it, hsv[1], hsv[2]).toArgb()) },
            modifier = Modifier.testTag("settings.glass.hue").settingsSearchTarget("glass.hue"),
        )
    }
    SettingsEntryVisibility(visible = chosen.isSpecified) {
        GlassSlider("tintStrength", stringResource(R.string.glass_effect_tint_strength), config.tintStrength, glassProfileDefaults(config.quality).tintStrength, 0f..1f, percentLabel((config.tintStrength * 100).roundToInt()), R.drawable.drop_half_fill, inputScale = 100f, onChange = onStrength)
    }
}

@Composable
internal fun GlassAvailabilityMessage(visible: Boolean, @StringRes label: Int, ink: Color) {
    SettingsEntryVisibility(visible) {
        Text(stringResource(label), color = ink.copy(alpha = .66f), style = typography().xxs, modifier = Modifier.padding(18.dp))
    }
}

@Composable
internal fun GlassSection(@StringRes title: Int, showGroupHeading: Boolean, content: @Composable () -> Unit) {
    SettingsSectionCard(
        title = stringResource(title),
        groupTitleRes = if (showGroupHeading) GlassSectionGroupTitles[title] else null,
        icon = when (title) {
            R.string.glass_effect_group_material -> R.drawable.settings
            R.string.glass_effect_group_edges -> R.drawable.resize
            R.string.glass_effect_group_readability -> R.drawable.eye_off
            else -> R.drawable.color_palette
        },
        content = content,
    )
}

@Composable
internal fun GlassSlider(
    id: String,
    label: String,
    value: Float,
    defaultValue: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    @DrawableRes icon: Int,
    inputScale: Float = 1f,
    onChange: (Float) -> Unit,
) {
    SliderSettingsEntry(
        title = label, text = "", state = value, range = range, icon = icon,
        stepSize = 0f, defaultValue = defaultValue, toDisplay = { readout }, onSlide = onChange, inputScale = inputScale,
        modifier = Modifier.testTag("settings.glass.slider.$label").settingsSearchTarget("glass.$id"),
    )
}

@Composable
internal fun GlassSwitch(id: String, @StringRes label: Int, checked: Boolean, @DrawableRes icon: Int, onChange: (Boolean) -> Unit) {
    OtherSwitchSettingEntry(title = stringResource(label), text = "", isChecked = checked, icon = icon, onCheckedChange = onChange, modifier = Modifier.settingsSearchTarget("glass.$id"))
}
