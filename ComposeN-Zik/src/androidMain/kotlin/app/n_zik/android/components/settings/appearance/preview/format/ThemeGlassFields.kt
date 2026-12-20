package app.n_zik.android.components.settings.appearance.preview.format

import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassContextArea
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.policy.glassAmountKey
import app.n_zik.android.components.glass.policy.glassBlurKey
import app.n_zik.android.components.glass.policy.glassCustomColorKey
import app.n_zik.android.components.glass.policy.glassDepthEffectKey
import app.n_zik.android.components.glass.policy.glassDepthKey
import app.n_zik.android.components.glass.policy.glassDialogDimmingKey
import app.n_zik.android.components.glass.policy.glassDispersionKey
import app.n_zik.android.components.glass.policy.glassEnabledDefault
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.glass.policy.glassFilmKey
import app.n_zik.android.components.glass.policy.glassIndicatorOpacityKey
import app.n_zik.android.components.glass.policy.glassJellyEnabledKey
import app.n_zik.android.components.glass.policy.glassJellyIntensityKey
import app.n_zik.android.components.glass.policy.glassMenuDimmingKey
import app.n_zik.android.components.glass.policy.glassOptimizationEnabledKey
import app.n_zik.android.components.glass.policy.glassProfileDefaults
import app.n_zik.android.components.glass.policy.glassQualityKey
import app.n_zik.android.components.glass.policy.glassRimKey
import app.n_zik.android.components.glass.policy.glassRippleEnabledKey
import app.n_zik.android.components.glass.policy.glassRippleIntensityKey
import app.n_zik.android.components.glass.policy.glassRippleSizeKey
import app.n_zik.android.components.glass.policy.glassTintSourceKey
import app.n_zik.android.components.glass.policy.glassTintStrengthKey
import app.n_zik.android.components.glass.policy.glassVibrancyKey
import app.n_zik.android.components.glass.policy.mode
import app.n_zik.android.components.glass.policy.glassSettingsFromPreferences

private val legacyGlassAreas = setOf(GlassArea.Nav, GlassArea.MiniPlayer, GlassArea.NowPlaying)
private val glassModes = GlassAreaMode.entries.map { it.name }.toSet()

internal fun ThemeFields.glass(schemaVersion: Int) {
    val defaults = glassProfileDefaults(GlassQuality.Balanced)
    flag("enabled", glassEnabledKey, glassEnabledDefault)
    option<GlassTintSource>("tintSource", glassTintSourceKey, GlassTintSource.None)
    option<GlassAreaMode>("navigation", GlassArea.Nav.preferenceKey, GlassAreaMode.GlassAndContour)
    option<GlassAreaMode>("miniPlayer", GlassArea.MiniPlayer.preferenceKey, GlassAreaMode.GlassAndContour)
    option<GlassAreaMode>("nowPlaying", GlassArea.NowPlaying.preferenceKey, GlassAreaMode.GlassAndContour)
    optional("quality") { option<GlassQuality>("quality", glassQualityKey, GlassQuality.Balanced) }
    optional("customColor") { integer("customColor", glassCustomColorKey, defaults.customColor) }
    optional("tintStrength") { number("tintStrength", glassTintStrengthKey, 0.0..1.0, defaults.tintStrength) }
    optional("vibrancy") { number("vibrancy", glassVibrancyKey, 0.0..2.0, defaults.vibrancy) }
    optional("blur") { number("blur", glassBlurKey, 0.0..24.0, defaults.blur) }
    optional("film") { number("film", glassFilmKey, 0.0..1.0, defaults.film) }
    optional("indicatorOpacity") { number("indicatorOpacity", glassIndicatorOpacityKey, 0.0..1.0, defaults.indicatorOpacity) }
    optional("dialogDimming") { number("dialogDimming", glassDialogDimmingKey, 0.0..1.0, defaults.dialogDimming) }
    optional("menuDimming") { number("menuDimming", glassMenuDimmingKey, 0.0..1.0, defaults.menuDimming) }
    optional("rim") { number("rim", glassRimKey, 0.0..1.0, defaults.rim) }
    optional("refractionHeight") { number("refractionHeight", glassDepthKey, 0.0..1.0, defaults.depth) }
    optional("refractionAmount") { number("refractionAmount", glassAmountKey, 0.0..1.0, defaults.amount) }
    optional("rippleIntensity") { number("rippleIntensity", glassRippleIntensityKey, 0.0..1.0, defaults.rippleIntensity) }
    optional("rippleSize") { number("rippleSize", glassRippleSizeKey, 0.5..2.0, defaults.rippleSize) }
    optional("jellyIntensity") { number("jellyIntensity", glassJellyIntensityKey, 0.0..1.0, defaults.jellyIntensity) }
    optional("dispersion") { flag("dispersion", glassDispersionKey, defaults.dispersion) }
    optional("depthEffect") { flag("depthEffect", glassDepthEffectKey, defaults.depthEffect) }
    optional("rippleEnabled") { flag("rippleEnabled", glassRippleEnabledKey, defaults.rippleEnabled) }
    optional("jellyEnabled") { flag("jellyEnabled", glassJellyEnabledKey, defaults.jellyEnabled) }
    optional("optimizationEnabled") { flag("optimizationEnabled", glassOptimizationEnabledKey, defaults.optimizationEnabled) }
    optional("areas") {
        group("areas") {
            GlassArea.entries.filterNot {
                it in legacyGlassAreas || (schemaVersion < ThemeAppearanceV3 && it in systemBarGlassAreas)
            }.forEach { area ->
                val field = wireName(area.name)
                optional(field) { option<GlassAreaMode>(field, area.preferenceKey, defaults.mode(area)) }
            }
        }
    }
    optional("contextModes") {
        group("contextModes") {
            GlassScope.entries.filter { it.areas.isNotEmpty() }.forEach { scope ->
                val name = wireName(scope.name)
                optional(name) {
                    group(name) {
                        scope.areas.forEach { area ->
                            val field = wireName(area.name)
                            optional(field) {
                                val key = GlassContextArea(scope, area).preferenceKey
                                option(field, key, "Inherit", glassModes + "Inherit")
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun portableGlassPreferences(
    preferences: Map<String, *>,
    defaultQuality: GlassQuality,
): Map<String, Any> {
    val settings = glassSettingsFromPreferences(preferences, defaultQuality)
    return buildMap {
        put(glassTintSourceKey, settings.source.name)
        put(glassQualityKey, settings.quality.name)
        put(glassCustomColorKey, settings.customColor)
        put(glassTintStrengthKey, settings.tintStrength)
        put(glassVibrancyKey, settings.vibrancy)
        put(glassBlurKey, settings.blur)
        put(glassFilmKey, settings.film)
        put(glassIndicatorOpacityKey, settings.indicatorOpacity)
        put(glassDialogDimmingKey, settings.dialogDimming)
        put(glassMenuDimmingKey, settings.menuDimming)
        put(glassRimKey, settings.rim)
        put(glassDepthKey, settings.depth)
        put(glassAmountKey, settings.amount)
        put(glassRippleIntensityKey, settings.rippleIntensity)
        put(glassRippleSizeKey, settings.rippleSize)
        put(glassJellyIntensityKey, settings.jellyIntensity)
        put(glassDispersionKey, settings.dispersion)
        put(glassDepthEffectKey, settings.depthEffect)
        put(glassRippleEnabledKey, settings.rippleEnabled)
        put(glassJellyEnabledKey, settings.jellyEnabled)
        put(glassOptimizationEnabledKey, settings.optimizationEnabled)
        GlassArea.entries.forEach { area -> put(area.preferenceKey, settings.mode(area).name) }
        settings.contextModes.forEach { (context, mode) -> put(context.preferenceKey, mode.name) }
    }
}
