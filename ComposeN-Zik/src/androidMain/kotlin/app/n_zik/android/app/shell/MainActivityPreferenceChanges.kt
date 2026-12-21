package app.n_zik.android.app.shell

import android.content.SharedPreferences
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.design.theme.configuredApplicationPalette
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.design.theme.forPaletteMode
import app.n_zik.android.design.theme.withColor
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.client.ProfileProxyError
import app.n_zik.android.core.network.client.applyProfileProxy
import app.n_zik.android.data.settings.applyFontPaddingKey
import app.n_zik.android.data.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customColorKey
import app.n_zik.android.data.settings.customThemeDark_Background0Key
import app.n_zik.android.data.settings.customThemeDark_Background1Key
import app.n_zik.android.data.settings.customThemeDark_Background2Key
import app.n_zik.android.data.settings.customThemeDark_Background3Key
import app.n_zik.android.data.settings.customThemeDark_Background4Key
import app.n_zik.android.data.settings.customThemeDark_TextKey
import app.n_zik.android.data.settings.customThemeDark_accentKey
import app.n_zik.android.data.settings.customThemeDark_iconButtonPlayerKey
import app.n_zik.android.data.settings.customThemeDark_textDisabledKey
import app.n_zik.android.data.settings.customThemeDark_textSecondaryKey
import app.n_zik.android.data.settings.customThemeLight_Background0Key
import app.n_zik.android.data.settings.customThemeLight_Background1Key
import app.n_zik.android.data.settings.customThemeLight_Background2Key
import app.n_zik.android.data.settings.customThemeLight_Background3Key
import app.n_zik.android.data.settings.customThemeLight_Background4Key
import app.n_zik.android.data.settings.customThemeLight_TextKey
import app.n_zik.android.data.settings.customThemeLight_accentKey
import app.n_zik.android.data.settings.customThemeLight_iconButtonPlayerKey
import app.n_zik.android.data.settings.customThemeLight_textDisabledKey
import app.n_zik.android.data.settings.customThemeLight_textSecondaryKey
import app.n_zik.android.data.settings.disableClosingPlayerSwipingDownKey
import app.n_zik.android.data.settings.disablePlayerHorizontalSwipeKey
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.fontTypeKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.isProxyEnabledKey
import app.n_zik.android.data.settings.languageAppKey
import app.n_zik.android.data.settings.miniPlayerTypeKey
import app.n_zik.android.data.settings.navigationBarPositionKey
import app.n_zik.android.data.settings.navigationBarTypeKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerThumbnailSizeKey
import app.n_zik.android.data.settings.playerVisualizerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.proxyHostnameKey
import app.n_zik.android.data.settings.proxyModeKey
import app.n_zik.android.data.settings.proxyPortKey
import app.n_zik.android.data.settings.proxyUsernameKey
import app.n_zik.android.data.settings.restartActivityKey
import app.n_zik.android.data.settings.showSearchTabKey
import app.n_zik.android.data.settings.showTotalTimeQueueKey
import app.n_zik.android.data.settings.thumbnailRoundnessDpKey
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.android.data.settings.useSystemFontKey
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.BoundedCornerSize
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.core.configuration.localeListForAppLanguage
import app.n_zik.android.core.configuration.shouldRecreateActivity
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.integration.widgets.NZikWidgetManager

internal fun MainActivity.mainActivityPreferenceChanges(
    coroutineScope: CoroutineScope,
    systemIsDark: () -> Boolean,
    appearance: () -> Appearance,
    setAppearance: (Appearance) -> Unit,
    updateAppearance: (Appearance, Boolean) -> Unit,
    refreshDynamicPalette: () -> Unit,
    cancelDynamicAppearance: () -> Unit,
): SharedPreferences.OnSharedPreferenceChangeListener =
    SharedPreferences.OnSharedPreferenceChangeListener { sharedPreferences, key ->
        when (key) {
            languageAppKey -> {
                // AppCompat recreates the activity to apply the new locale (locale is not in the
                // activity-level configChanges), so the language switches live without a restart.
                val lang = sharedPreferences.getEnum(languageAppKey, Languages.System)
                if (shouldRecreateActivity(Database.isClosed)) {
                    AppCompatDelegate.setApplicationLocales(localeListForAppLanguage(lang))
                    Timber.tag("MainActivity").d("Language changed: $lang")
                } else {
                    Timber.tag("MainActivity").w("Language changed: $lang - locale apply skipped, database closed")
                }
            }

            effectRotationKey, playerThumbnailSizeKey,
            playerVisualizerTypeKey,
            disablePlayerHorizontalSwipeKey,
            disableClosingPlayerSwipingDownKey,
            showSearchTabKey,
            navigationBarPositionKey,
            navigationBarTypeKey,
            showTotalTimeQueueKey,
            backgroundProgressKey,
            transitionEffectKey,
            playerBackgroundColorsKey,
            miniPlayerTypeKey,
            hideStatusBarKey,
            restartActivityKey
                -> {
                if (shouldRecreateActivity(Database.isClosed)) {
                    this@mainActivityPreferenceChanges.recreate()
                    Timber.tag("MainActivity").d("recreate()")
                } else {
                    Timber.tag("MainActivity").w("recreate() skipped for $key: database closed")
                }
            }

            isProxyEnabledKey, proxyHostnameKey, proxyPortKey, proxyModeKey, proxyUsernameKey -> {
                when (applyProfileProxy(this@mainActivityPreferenceChanges)) {
                    ProfileProxyError.InvalidPort -> {
                        val port = getString(R.string.settings_proxy_port_label)
                        val error = getString(R.string.common_validation_invalid_input)
                        Toaster.e("$port · $error")
                    }
                    ProfileProxyError.InvalidHostname -> Toaster.e(R.string.network_proxy_invalid_hostname)
                    null -> Unit
                }
            }

            dynamicThemeRespectBrightnessKey -> {
                if (binder == null && preferences.getEnum(colorPaletteNameKey, ColorPaletteName.Dynamic) != ColorPaletteName.Dynamic) {
                    coroutineScope.launch(NzikDispatchers.DATA) {
                        NZikWidgetManager.updateIdleWidgets(this@mainActivityPreferenceChanges)
                    }
                }
            }

            colorPaletteNameKey, colorPaletteModeKey, customColorKey,
            customThemeLight_Background0Key,
            customThemeLight_Background1Key,
            customThemeLight_Background2Key,
            customThemeLight_Background3Key,
            customThemeLight_Background4Key,
            customThemeLight_TextKey,
            customThemeLight_textSecondaryKey,
            customThemeLight_textDisabledKey,
            customThemeLight_iconButtonPlayerKey,
            customThemeLight_accentKey,
            customThemeDark_Background0Key,
            customThemeDark_Background1Key,
            customThemeDark_Background2Key,
            customThemeDark_Background3Key,
            customThemeDark_Background4Key,
            customThemeDark_TextKey,
            customThemeDark_textSecondaryKey,
            customThemeDark_textDisabledKey,
            customThemeDark_iconButtonPlayerKey,
            customThemeDark_accentKey,
                -> {
                val colorPaletteName =
                    sharedPreferences.getEnum(
                        colorPaletteNameKey,
                        ColorPaletteName.Dynamic
                    )

                val colorPaletteMode =
                    sharedPreferences.getEnum(
                        colorPaletteModeKey,
                        ColorPaletteMode.System
                    )

                if (colorPaletteName == ColorPaletteName.Dynamic) {
                    refreshDynamicPalette()
                } else {
                    cancelDynamicAppearance()

                    val colorPalette = configuredApplicationPalette(
                        this@mainActivityPreferenceChanges,
                        sharedPreferences,
                        colorPaletteName,
                        colorPaletteMode,
                        systemIsDark(),
                    ) {
                        Color(monet.getAccentColor(this@mainActivityPreferenceChanges))
                    }
                    val normalized = appearance().copy(
                        colorPalette = colorPalette,
                        typography = appearance().typography.withColor(colorPalette.text),
                    ).forPaletteMode(colorPaletteMode)

                    updateAppearance(normalized, true)
                }
            }

            thumbnailRoundnessDpKey -> {
                val thumbnailRoundnessDp =
                    sharedPreferences.getFloat(thumbnailRoundnessDpKey, 12f)

                setAppearance(appearance().copy(
                    thumbnailShape = if (thumbnailRoundnessDp >= 48f) CircleShape else RoundedCornerShape(BoundedCornerSize(thumbnailRoundnessDp.dp, 0.25f))
                ))
            }

            artistThumbnailRoundnessDpKey -> {
                val artistThumbnailRoundnessDp =
                    sharedPreferences.getFloat(artistThumbnailRoundnessDpKey, 48f)

                setAppearance(appearance().copy(
                    artistThumbnailShape = if (artistThumbnailRoundnessDp >= 48f) CircleShape else RoundedCornerShape(BoundedCornerSize(artistThumbnailRoundnessDp.dp, 0.25f))
                ))
            }

            "uiRoundnessDpKey" -> {
                val uiRoundnessDp = sharedPreferences.getFloat(key, 25f)
                setAppearance(appearance().copy(
                    uiRoundnessShape = RoundedCornerShape(BoundedCornerSize(uiRoundnessDp.dp, 0.4f))
                ))
            }

            useSystemFontKey, applyFontPaddingKey, fontTypeKey -> {
                val useSystemFont =
                    sharedPreferences.getBoolean(useSystemFontKey, false)
                val applyFontPadding =
                    sharedPreferences.getBoolean(applyFontPaddingKey, false)
                val fontType =
                    sharedPreferences.getEnum(fontTypeKey, FontType.Rubik)

                setAppearance(appearance().copy(
                    typography = typographyOf(
                        appearance().colorPalette.text,
                        useSystemFont,
                        applyFontPadding,
                        fontType
                    ),
                ))
            }
        }
    }
