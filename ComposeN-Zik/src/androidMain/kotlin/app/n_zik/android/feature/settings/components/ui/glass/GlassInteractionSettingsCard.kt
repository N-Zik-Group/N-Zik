package app.n_zik.android.feature.settings.components.ui.glass

import kotlin.math.roundToInt

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.core.formatting.percentLabel
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.glassJellyEnabledKey
import app.n_zik.android.design.glass.policy.glassJellyIntensityKey
import app.n_zik.android.design.glass.policy.glassProfileDefaults
import app.n_zik.android.design.glass.policy.glassRippleEnabledKey
import app.n_zik.android.design.glass.policy.glassRippleIntensityKey
import app.n_zik.android.design.glass.policy.glassRippleSizeKey
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SliderSettingsEntry
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

/** Shared by onboarding and settings; optical presets leave these interaction choices intact. */
@Composable
internal fun GlassInteractionSettingsCard(
    config: GlassSettings,
    store: GlassStore,
    showGroupHeading: Boolean = false,
) {
    val defaults = glassProfileDefaults(config.quality)
    SettingsSectionCard(
        title = stringResource(R.string.glass_effect_group_interactions),
        groupTitleRes = R.string.settings_group_glass_feedback.takeIf { showGroupHeading },
        icon = R.drawable.sparkles,
        content = {
            OtherSwitchSettingEntry(
                title = stringResource(R.string.glass_effect_ripple_enabled),
                text = stringResource(R.string.glass_effect_ripple_description),
                icon = R.drawable.sparkles,
                isChecked = config.rippleEnabled,
                onCheckedChange = { store.setBoolean(glassRippleEnabledKey, it) },
                modifier = Modifier.testTag("settings.glass.ripple.enabled").settingsSearchTarget("glass.ripple.enabled"),
            )
            SettingsEntryVisibility(config.rippleEnabled) {
                InteractionSlider(R.string.glass_effect_ripple_intensity, R.string.glass_effect_ripple_intensity_description,
                    config.rippleIntensity, 0f..1f, defaults.rippleIntensity, "ripple.intensity", R.drawable.eye,
                ) { store.setFloat(glassRippleIntensityKey, it) }
                InteractionSlider(R.string.glass_effect_ripple_size, R.string.glass_effect_ripple_size_description,
                    config.rippleSize, .5f..2f, defaults.rippleSize, "ripple.size", R.drawable.resize,
                ) { store.setFloat(glassRippleSizeKey, it) }
            }
            OtherSwitchSettingEntry(
                title = stringResource(R.string.glass_effect_jelly_enabled),
                text = stringResource(R.string.glass_effect_jelly_description),
                icon = R.drawable.shake_gesture,
                isChecked = config.jellyEnabled,
                onCheckedChange = { store.setBoolean(glassJellyEnabledKey, it) },
                modifier = Modifier.testTag("settings.glass.jelly.enabled").settingsSearchTarget("glass.jelly.enabled"),
            )
            SettingsEntryVisibility(config.jellyEnabled) {
                InteractionSlider(R.string.glass_effect_jelly_intensity, R.string.glass_effect_jelly_intensity_description,
                    config.jellyIntensity, 0f..1f, defaults.jellyIntensity, "jelly.intensity", R.drawable.slow_motion,
                ) { store.setFloat(glassJellyIntensityKey, it) }
            }
        },
    )
}

/** Only the dependent controls animate; their saved values survive switching the effect off. */
@Composable
private fun InteractionSlider(
    @StringRes title: Int,
    @StringRes description: Int,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    tag: String,
    @DrawableRes icon: Int,
    onChange: (Float) -> Unit,
) {
    SliderSettingsEntry(
        title = stringResource(title), text = stringResource(description),
        state = value, range = range, icon = icon,
        stepSize = 0f, defaultValue = defaultValue, toDisplay = { percentLabel((it * 100).roundToInt()) },
        inputScale = 100f, onSlide = onChange,
        modifier = Modifier.testTag("settings.glass.$tag").settingsSearchTarget("glass.$tag"),
    )
}

internal fun glassInteractionKeywordResources(): List<Int> = listOf(
    R.string.glass_effect_group_interactions,
    R.string.glass_effect_ripple_enabled, R.string.glass_effect_ripple_description,
    R.string.glass_effect_ripple_intensity, R.string.glass_effect_ripple_intensity_description,
    R.string.glass_effect_ripple_size, R.string.glass_effect_ripple_size_description,
    R.string.glass_effect_jelly_enabled, R.string.glass_effect_jelly_description,
    R.string.glass_effect_jelly_intensity, R.string.glass_effect_jelly_intensity_description,
)
