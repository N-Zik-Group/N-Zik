package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.content.SharedPreferences
import androidx.core.content.edit

import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreCompatibility
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeLegacyMaxVersionCode
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.actionExpandedKey
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.albumCoverRotationKey
import app.n_zik.android.data.settings.animatedGradientKey
import app.n_zik.android.data.settings.applyFontPaddingKey
import app.n_zik.android.data.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.data.settings.buttonzoomoutKey
import app.n_zik.android.data.settings.chromeCollapseDistanceKey
import app.n_zik.android.data.settings.controlsExpandedKey
import app.n_zik.android.data.settings.coverThumbnailAnimationKey
import app.n_zik.android.data.settings.effectRotationKey
import app.n_zik.android.data.settings.floatActionIconOffsetXkey
import app.n_zik.android.data.settings.floatActionIconOffsetYkey
import app.n_zik.android.data.settings.fontTypeKey
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.miniQueueExpandedKey
import app.n_zik.android.data.settings.multiFloatActionIconOffsetXkey
import app.n_zik.android.data.settings.multiFloatActionIconOffsetYkey
import app.n_zik.android.data.settings.nowPlayingIndicatorKey
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.queueDurationExpandedKey
import app.n_zik.android.data.settings.rotatingAlbumCoverKey
import app.n_zik.android.data.settings.showButtonPlayerLyricsKey
import app.n_zik.android.data.settings.showCoverThumbnailAnimationKey
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.data.settings.showStatsListeningTimeKey
import app.n_zik.android.data.settings.showTopActionsBarKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.statsExpandedKey
import app.n_zik.android.data.settings.swipeAnimationsNoThumbnailKey
import app.n_zik.android.data.settings.timelineExpandedKey
import app.n_zik.android.data.settings.titleExpandedKey
import app.n_zik.android.data.settings.uiRoundnessDpKey
import app.n_zik.android.data.settings.useSystemFontKey
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeCategory
import app.n_zik.android.feature.settings.components.appearance.preview.format.ThemeSettings
import app.n_zik.android.feature.settings.components.appearance.preview.format.UseThemeDefault
import app.n_zik.android.feature.settings.components.appearance.preview.format.clipAndLyricsAppearanceKeys
import app.n_zik.android.feature.settings.components.appearance.preview.format.portableBurgerKeys
import app.n_zik.android.feature.settings.components.appearance.preview.format.portableLyricsKeys
import app.n_zik.android.feature.settings.components.appearance.preview.format.stockDeviceSortVisibilityKeys
import app.n_zik.android.feature.settings.components.appearance.preview.format.stockLibraryToolbarKeys
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearancePublicationMinimumVersionCode
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeSchemaMinimumVersionCode
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.dialog.player.MiniPlayerButtonsSettingsDialog

internal enum class StoreGroup { Colors, PlayerAndQueue, Glass, Font, Navigation, PageLayout, Lyrics, Animations }

internal data class StoreAppearance(
    val document: String,
    val size: Int,
    val groups: Map<StoreGroup, ThemeSettings>,
) {
    val minimumVersionCode: Int by lazy { themeAppearancePublicationMinimumVersionCode(document) }
}

internal enum class StoreSupport { Supported, Pending, RequiresUpdate, Legacy }

internal const val FirstThemeStoreVersionCode = 97

internal fun StoreTheme.withMinimumCompatibility(): StoreTheme = copy(
    compatibility = StoreCompatibility(compatibility.minVersionCode?.coerceAtLeast(FirstThemeStoreVersionCode)),
)

internal fun StoreCompatibility.supportAt(versionCode: Int): StoreSupport = when {
    minVersionCode == null -> StoreSupport.Pending
    versionCode < maxOf(FirstThemeStoreVersionCode, minVersionCode) -> StoreSupport.RequiresUpdate
    else -> StoreSupport.Supported
}

internal fun StoreTheme.supportAt(versionCode: Int): StoreSupport {
    val support = compatibility.supportAt(versionCode)
    if (support == StoreSupport.Supported && versionCode < themeSchemaMinimumVersionCode(schemaVersion)) {
        return StoreSupport.RequiresUpdate
    }
    // Earlier V2 appearances used V1 manifest envelopes and already declared a minimum of 99.
    return if (support == StoreSupport.Supported && schemaVersion == 1 &&
        (compatibility.minVersionCode ?: 0) <= ThemeLegacyMaxVersionCode && versionCode > ThemeLegacyMaxVersionCode
    ) StoreSupport.Legacy else support
}

internal fun Map<ThemeCategory, ThemeSettings>.toStoreGroups(): Map<StoreGroup, ThemeSettings> {
    val groups = mutableMapOf<StoreGroup, ThemeSettings>()
    for ((category, settings) in this) {
        for ((group, fields) in settings.plain.entries.groupBy { storeGroup(category, it.key) }) {
            val previous = groups[group]
            groups[group] = ThemeSettings(
                previous?.plain.orEmpty() + fields.associate { it.key to it.value },
                previous?.glass.orEmpty() + settings.glass,
            )
        }
    }
    return groups
}

private val fullscreenLyricsKeys = setOf(
    queueDurationExpandedKey, titleExpandedKey, timelineExpandedKey, controlsExpandedKey,
    miniQueueExpandedKey, statsExpandedKey, actionExpandedKey,
)

private val animationKeys = setOf(
    animatedGradientKey, m3eAlwaysShowShapesKey, showCoverThumbnailAnimationKey, coverThumbnailAnimationKey, albumCoverRotationKey,
    rotatingAlbumCoverKey, swipeAnimationsNoThumbnailKey, effectRotationKey, buttonzoomoutKey, nowPlayingIndicatorKey,
)

private fun storeGroup(category: ThemeCategory, key: String): StoreGroup = when (category) {
    ThemeCategory.COLORS -> StoreGroup.Colors
    ThemeCategory.GLASS -> StoreGroup.Glass
    ThemeCategory.NAVIGATION -> when (key) {
        in ToolbarSurface.PLAYER_TOP.preferenceKeys, in ToolbarSurface.QUEUE.preferenceKeys -> StoreGroup.PlayerAndQueue
        fontTypeKey, useSystemFontKey, applyFontPaddingKey -> StoreGroup.Font
        hideStatusBarKey, showFloatingIconKey, uiRoundnessDpKey, artistThumbnailRoundnessDpKey,
        Preference.HOME_ARTIST_ITEM_SIZE.key, Preference.HOME_ALBUM_ITEM_SIZE.key, Preference.HOME_LIBRARY_ITEM_SIZE.key,
        in Preference.libraryPresentationKeys, Preference.SEARCH_RESULT_GRID_STATES.key, showFoldersOnDeviceKey, showStatsListeningTimeKey,
        floatActionIconOffsetXkey, floatActionIconOffsetYkey, multiFloatActionIconOffsetXkey,
        multiFloatActionIconOffsetYkey -> StoreGroup.PageLayout
        else -> StoreGroup.Navigation
    }
    ThemeCategory.PLAYER_AND_QUEUE -> when {
        key == showlyricsthumbnailKey || key == showButtonPlayerLyricsKey || key in portableLyricsKeys || key in fullscreenLyricsKeys -> StoreGroup.Lyrics
        key in animationKeys -> StoreGroup.Animations
        else -> StoreGroup.PlayerAndQueue
    }
}

internal fun StoreAppearance.selectedSettings(
    compatibility: StoreCompatibility,
    versionCode: Int,
    selection: Set<StoreGroup>,
): ThemeSettings? {
    if (compatibility.supportAt(versionCode) != StoreSupport.Supported || versionCode < minimumVersionCode) return null
    return selectedGroups(selection)
}

internal fun StoreAppearance.selectedSettings(
    theme: StoreTheme,
    versionCode: Int,
    selection: Set<StoreGroup>,
    bundled: Boolean = false,
): ThemeSettings? {
    val isStock = bundled && theme.themeId == BundledThemeId
    if (theme.supportAt(versionCode) != StoreSupport.Supported) return null
    val selected = selectedSettings(theme.compatibility, versionCode, selection) ?: return null
    if (!isStock) return selected

    // Stock resets local defaults without requiring optional fields in its portable document.
    val defaults = buildList {
        if (StoreGroup.Animations in selection) add(m3eAlwaysShowShapesKey)
        if (StoreGroup.PageLayout in selection) addAll(Preference.libraryPresentationKeys)
        if (StoreGroup.Navigation in selection) {
            add(chromeCollapseDistanceKey)
            addAll(stockLibraryToolbarKeys(includeLegacySize = true))
            addAll(stockDeviceSortVisibilityKeys())
            addAll(DataStoreUtils.OPTIONAL_BURGER_MENU_SHORTCUTS.map(DataStoreUtils::burgerMenuToggleKey))
        }
        if (StoreGroup.PlayerAndQueue in selection) {
            addAll(clipAndLyricsAppearanceKeys)
            addAll(MiniPlayerButtonsSettingsDialog.preferenceKeys())
            add(showTopActionsBarKey)
            add(playerActionBarButtonOrderKey)
            add(actionspacedevenlyKey)
            add(playbackFadeAudioDurationKey)
            add(miniPlayerQualityKey)
            add(playerMenuQualityKey)
            add(playerTimelineQualityKey)
            add(playerActionBarWidthKey)
            add(playerActionBarFollowsTimelineKey)
            add(playerActionBarTopSlotsKey)
            add(playerActionBarBottomAudioVideoKey)
            add(visualizerCoverDimmingOpacityKey)
        }
        if (StoreGroup.Lyrics in selection) {
            add(lyricsCoverDimmingEnabledKey)
            add(lyricsCoverDimmingOpacityKey)
        }
        ToolbarSurface.entries.forEach { surface ->
            if (storeGroup(ThemeCategory.NAVIGATION, surface.orderKey) in selection) {
                addAll(surface.preferenceKeys)
            }
        }
    }
    return selected.copy(plain = selected.plain + defaults.associateWith { UseThemeDefault })
}

private fun StoreAppearance.selectedGroups(selection: Set<StoreGroup>): ThemeSettings? {
    val selected = groups.filterKeys { it in selection }.values
    if (selected.isEmpty()) return null
    val plain = selected.flatMap { it.plain.entries }.associate { it.key to it.value }
    return ThemeSettings(
        plain = withLegacyPlayerActionBarFallbacks(plain),
        glass = selected.flatMap { it.glass.entries }.associate { it.key to it.value },
    )
}

private fun withLegacyPlayerActionBarFallbacks(plain: Map<String, Any>): Map<String, Any> {
    if (playerActionBarTopSlotsKey in plain) return plain
    val playerTop = ToolbarSurface.PLAYER_TOP
    val hasLegacyTopVisibility = showTopActionsBarKey in plain
    return plain + buildMap {
        if (hasLegacyTopVisibility || playerTop.preferenceKeys.any(plain::containsKey)) {
            put(playerActionBarTopSlotsKey, UseThemeDefault)
        }
        if (playerActionBarBottomAudioVideoKey !in plain &&
            (hasLegacyTopVisibility || playerActionBarButtonOrderKey in plain ||
                playerTop.visibilityKey(ToolbarAction.AUDIO_VIDEO) in plain)
        ) {
            put(playerActionBarBottomAudioVideoKey, UseThemeDefault)
        }
    }
}

internal fun ThemeSettings.applyTo(
    preferences: SharedPreferences,
    glassPreferences: SharedPreferences,
    appSettings: SharedPreferences = preferences,
): () -> Unit {
    val menu = plain.filterKeys { it in portableBurgerKeys }
    val profileAppearance = plain - menu.keys
    val previousMenu = appSettings.all.filterKeys { it in menu }
    val previousPlain = preferences.all.filterKeys { it in profileAppearance }
    val previousGlass = glassPreferences.all.filterKeys { it in glass }
    preferences.writeThemeValues(profileAppearance, profileAppearance.keys)
    appSettings.writeThemeValues(menu, menu.keys)
    glassPreferences.writeThemeValues(glass, glass.keys)
    return {
        // Preserve any edits made after applying the theme.
        val currentPlain = preferences.all
        val currentGlass = glassPreferences.all
        val currentMenu = appSettings.all
        preferences.writeThemeValues(previousPlain, profileAppearance.keys.filter { key ->
            currentPlain[key] == profileAppearance[key].takeUnless { it == UseThemeDefault }
        })
        appSettings.writeThemeValues(previousMenu, menu.keys.filter { key ->
            currentMenu[key] == menu[key].takeUnless { it == UseThemeDefault }
        })
        glassPreferences.writeThemeValues(previousGlass, glass.keys.filter { currentGlass[it] == glass[it] })
    }
}

private fun SharedPreferences.writeThemeValues(values: Map<String, *>, keys: Collection<String>) {
    if (keys.isEmpty()) return
    edit {
        keys.forEach { key ->
            when (val value = values[key]) {
                is Boolean -> putBoolean(key, value)
                is Float -> putFloat(key, value)
                is Int -> putInt(key, value)
                is Long -> putLong(key, value)
                is String -> putString(key, value)
                is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                null, UseThemeDefault -> remove(key)
                else -> error("Unsupported preference type")
            }
        }
    }
}
