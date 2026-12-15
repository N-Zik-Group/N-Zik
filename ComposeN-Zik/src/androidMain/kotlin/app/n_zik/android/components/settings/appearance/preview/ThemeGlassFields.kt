package app.n_zik.android.components.settings.appearance.preview

import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassAreaMode
import app.n_zik.android.components.glass.GlassContextArea
import app.n_zik.android.components.glass.GlassQuality
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.GlassTintSource
import app.n_zik.android.components.glass.glassAmountKey
import app.n_zik.android.components.glass.glassBlurKey
import app.n_zik.android.components.glass.glassCustomColorKey
import app.n_zik.android.components.glass.glassDepthEffectKey
import app.n_zik.android.components.glass.glassDepthKey
import app.n_zik.android.components.glass.glassDialogDimmingKey
import app.n_zik.android.components.glass.glassDispersionKey
import app.n_zik.android.components.glass.glassEnabledDefault
import app.n_zik.android.components.glass.glassEnabledKey
import app.n_zik.android.components.glass.glassFilmKey
import app.n_zik.android.components.glass.glassIndicatorOpacityKey
import app.n_zik.android.components.glass.glassJellyEnabledKey
import app.n_zik.android.components.glass.glassJellyIntensityKey
import app.n_zik.android.components.glass.glassMenuDimmingKey
import app.n_zik.android.components.glass.glassOptimizationEnabledKey
import app.n_zik.android.components.glass.glassProfileDefaults
import app.n_zik.android.components.glass.glassQualityKey
import app.n_zik.android.components.glass.glassRimKey
import app.n_zik.android.components.glass.glassRippleEnabledKey
import app.n_zik.android.components.glass.glassRippleIntensityKey
import app.n_zik.android.components.glass.glassRippleSizeKey
import app.n_zik.android.components.glass.glassTintSourceKey
import app.n_zik.android.components.glass.glassTintStrengthKey
import app.n_zik.android.components.glass.glassVibrancyKey
import app.n_zik.android.components.glass.mode
import app.n_zik.android.components.glass.glassSettingsFromPreferences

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
