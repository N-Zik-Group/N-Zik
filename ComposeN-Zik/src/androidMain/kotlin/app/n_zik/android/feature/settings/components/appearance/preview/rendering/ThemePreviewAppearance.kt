package app.n_zik.android.feature.settings.components.appearance.preview.rendering

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kieronquinn.monetcompat.core.MonetCompat
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.app.navigation.header.DefaultChromeCollapseDp
import app.n_zik.android.components.settings.appearance.preview.archive.defaultThemeAppearanceDocument
import app.n_zik.android.components.settings.appearance.preview.rendering.ThemePreviewAssets
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.DefaultColorPaletteMode
import app.n_zik.android.data.settings.applyFontPaddingKey
import app.n_zik.android.data.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.data.settings.chromeCollapseDistanceKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customColorKey
import app.n_zik.android.data.settings.fontTypeKey
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.options.DefaultPlaybackFadeDuration
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.thumbnailRoundnessDpKey
import app.n_zik.android.data.settings.uiRoundnessDpKey
import app.n_zik.android.data.settings.useSystemFontKey
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.glass.policy.glassSettingsFromPreferences
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.BoundedCornerSize
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPaletteOf
import app.n_zik.android.design.styling.customColorPalette
import app.n_zik.android.design.styling.dynamicColorPaletteOf
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.design.theme.forPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.player.components.artwork.ArtworkColorSnapshot
import app.n_zik.android.feature.player.components.artwork.SharedArtworkColors
import app.n_zik.android.feature.player.components.artwork.rememberScopedArtworkColorRevision
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeSettings
import app.n_zik.android.feature.settings.components.appearance.preview.format.parseThemeAppearance

internal data class ThemePreviewAppearance(
    val preferences: Map<String, Any>,
    val appearance: Appearance,
    val glass: GlassSettings,
)

private val themePreviewDefaultPreferences by lazy {
    parseThemeAppearance(defaultThemeAppearanceDocument()).values
        .flatMap { it.plain.entries }.associate { it.toPair() } +
        mapOf(
            playbackFadeAudioDurationKey to DefaultPlaybackFadeDuration.name,
            chromeCollapseDistanceKey to DefaultChromeCollapseDp,
            miniPlayerQualityKey to true,
            playerMenuQualityKey to true,
            playerTimelineQualityKey to true,
        )
}

internal fun themePreviewPreferences(document: String?, glass: Boolean): ThemeSettings {
    val categories = document?.let { parseThemeAppearance(it, allowEmptyCategories = true) }.orEmpty()
    val preferences = categories.values.flatMap { it.plain.entries }.associate { it.toPair() }
    // Stock defaults belong to the demo. Applying an older theme still leaves omitted keys alone.
    val plain = themePreviewDefaultPreferences + preferences + (glassEnabledKey to glass)
    return ThemeSettings(plain, categories[ThemeCategory.GLASS]?.glass.orEmpty())
}

internal fun themePreviewFollowsSystem(document: String?): Boolean {
    val preferences = themePreviewPreferences(document, false).plain
    return !preferences.option(colorPaletteNameKey, ColorPaletteName.Dynamic).isAlwaysDark &&
        preferences.option(colorPaletteModeKey, DefaultColorPaletteMode) == ColorPaletteMode.System
}

@Composable
internal fun rememberThemePreviewAppearance(
    document: String?,
    glass: Boolean,
    paletteModeOverride: ColorPaletteMode? = null,
): ThemePreviewAppearance = rememberPreviewAppearance(document, glass, paletteModeOverride, false)

/** The foreground belongs to the user's app, independently of the demo document and artwork. */
@Composable
internal fun rememberThemePreviewProgressAppearance(): Appearance =
    rememberPreviewAppearance(null, false, null, true).appearance

@Composable
private fun rememberPreviewAppearance(
    document: String?,
    glass: Boolean,
    paletteModeOverride: ColorPaletteMode?,
    useApplicationPreferences: Boolean,
): ThemePreviewAppearance {
    val context = LocalContext.current.applicationContext
    val settings = remember(document, glass, useApplicationPreferences) {
        if (useApplicationPreferences) applicationPreviewSettings(context) else themePreviewPreferences(document, glass)
    }
    val preferences = remember(settings, paletteModeOverride) {
        if (paletteModeOverride == null) settings.plain
        else settings.plain + (colorPaletteModeKey to paletteModeOverride.name)
    }
    val glassPreferences = settings.glass
    val systemDark = isSystemInDarkTheme()
    val paletteName = preferences.option(colorPaletteNameKey, ColorPaletteName.Dynamic)
    val paletteMode = preferences.option(colorPaletteModeKey, DefaultColorPaletteMode)
    val dark = paletteMode != ColorPaletteMode.Light && (paletteMode != ColorPaletteMode.System || systemDark)
    val base = remember(context, paletteName, paletteMode, systemDark, preferences) {
        previewBasePalette(context, paletteName, paletteMode, systemDark, dark, preferences)
    }
    val artworkColors = if (!useApplicationPreferences && paletteName == ColorPaletteName.Dynamic) {
        rememberDemoArtworkColors(context)
    } else null
    val keepDark = preferences[dynamicThemeRespectBrightnessKey] == true
    val artworkPalette = remember(artworkColors, dark, keepDark, base) {
        artworkColors?.display(dark, keepDark)?.palette ?: base
    }
    val appearance = remember(artworkPalette, preferences, paletteMode) {
        previewAppearance(artworkPalette, preferences, paletteMode)
    }
    val glassSettings = remember(glass, glassPreferences) {
        glassSettingsFromPreferences(glassPreferences, GlassQuality.Balanced).copy(enabled = glass)
    }
    return ThemePreviewAppearance(preferences, appearance, glassSettings)
}

private inline fun <reified E : Enum<E>> Map<String, Any>.option(key: String, fallback: E): E =
    enumValues<E>().firstOrNull { it.name == this[key] } ?: fallback

private fun applicationPreviewSettings(context: Context): ThemeSettings {
    return ThemeSettings(buildMap {
        // MainActivity's app default is Dark; portable theme documents default to System.
        put(colorPaletteModeKey, ColorPaletteMode.Dark.name)
        context.preferences.all.forEach { (key, value) -> value?.let { put(key, it) } }
    })
}

private fun previewBasePalette(
    context: Context,
    paletteName: ColorPaletteName,
    paletteMode: ColorPaletteMode,
    systemDark: Boolean,
    dark: Boolean,
    preferences: Map<String, Any>,
): ColorPalette {
    val fallback = colorPaletteOf(paletteName, paletteMode, systemDark)
    return when (paletteName) {
        ColorPaletteName.CustomColor ->
            dynamicColorPaletteOf(Color(preferences[customColorKey] as? Int ?: Color.Green.hashCode()), dark)
        ColorPaletteName.Customized -> customColorPalette(fallback, paletteMode, systemDark) { key, default ->
            preferences[key] as? Int ?: default
        }
        ColorPaletteName.MaterialYou -> try {
            dynamicColorPaletteOf(Color(MonetCompat.setup(context).getAccentColor(context)), dark)
        } catch (error: IllegalStateException) {
            Timber.tag("ThemePreview").w(error, "Material You palette is unavailable")
            fallback
        }
        else -> fallback
    }
}

@Composable
private fun rememberDemoArtworkColors(context: Context): ArtworkColorSnapshot? {
    val atlasUri = remember(context) { ThemePreviewAssets.file(context, "atlas.jpg").toURI().toString() }
    val profile = ImageCacheFactory.rememberArtworkProfile()
    val revision = ImageCacheFactory.rememberLocalArtworkRevision(atlasUri, profile)
    val generation by SharedArtworkColors.generation.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val sourceRevision = rememberScopedArtworkColorRevision(atlasUri, profile)
    val colors by produceState<ArtworkColorSnapshot?>(null, context, atlasUri, profile, revision, generation, sourceRevision) {
        val loaded = try {
            SharedArtworkColors.load(context, atlasUri, profile = profile)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemePreview").w(error, "Demo artwork colors are unavailable")
            null
        }
        if (getActiveProfile(context) == profile) value = loaded
    }
    return colors
}

private fun previewAppearance(
    artworkPalette: ColorPalette,
    preferences: Map<String, Any>,
    paletteMode: ColorPaletteMode,
): Appearance {
    val radius = preferences[thumbnailRoundnessDpKey] as? Float ?: 12f
    val uiRadius = preferences[uiRoundnessDpKey] as? Float ?: 25f
    val artistRadius = preferences[artistThumbnailRoundnessDpKey] as? Float ?: 48f
    return Appearance(
        colorPalette = artworkPalette,
        typography = typographyOf(
            artworkPalette.text,
            preferences[useSystemFontKey] == true,
            preferences[applyFontPaddingKey] == true,
            preferences.option(fontTypeKey, FontType.Rubik),
        ),
        thumbnailShape = if (radius >= 48f) CircleShape else RoundedCornerShape(BoundedCornerSize(radius.dp, 0.25f)),
        uiRoundnessShape = RoundedCornerShape(BoundedCornerSize(uiRadius.dp, 0.4f)),
        artistThumbnailShape = if (artistRadius >= 48f) CircleShape else RoundedCornerShape(BoundedCornerSize(artistRadius.dp, 0.25f)),
    ).forPaletteMode(paletteMode)
}
