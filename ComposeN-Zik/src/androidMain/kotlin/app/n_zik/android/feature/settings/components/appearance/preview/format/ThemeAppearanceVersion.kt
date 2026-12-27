@file:JvmName("ThemePreviewFormatKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.settings.components.appearance.preview.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

import app.n_zik.android.feature.home.screen.feed.sections.showHomeHistoryKey
import app.n_zik.android.feature.home.screen.feed.sections.showQuickAccessKey
import app.n_zik.android.data.settings.homeSongsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsHistoryToolbarOrderKey
import app.n_zik.android.data.settings.homeSongsOrderKey
import app.n_zik.android.data.settings.quickPicksSectionOrderKey
import app.n_zik.android.data.settings.showHistoryAlbumsKey
import app.n_zik.android.data.settings.showHistoryArtistsKey
import app.n_zik.android.data.settings.showHistoryPlaylistsKey
import app.n_zik.android.data.settings.homeAlbumsOrderKey
import app.n_zik.android.data.settings.homeArtistsOrderKey
import app.n_zik.android.data.settings.homePlaylistsOrderKey
import app.n_zik.android.data.settings.showHistoryPlaylistKey
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.app.navigation.dock.DockToolbarPreferences
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.data.settings.backgroundProgressKey
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.videoSubtitleBackgroundKey
import app.n_zik.android.data.settings.autoHideLyricsButtonsKey
import app.n_zik.android.data.settings.autoHideVideoButtonsKey
import app.n_zik.android.data.settings.videoSubtitleSizeKey
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.showMiniPlayerSmartShuffleKey
import app.n_zik.android.data.settings.showButtonPlayerSmartShuffleKey
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.settings.components.appearance.preview.store.FirstThemeStoreVersionCode

private const val SPARSE_BOTTOM_ACTION_SPACING_MINIMUM_VERSION_CODE = 101

private const val PLAYER_ACTION_BAR_WIDTH_MINIMUM_VERSION_CODE = 101

internal val playerActionBarWidthKeys = setOf(playerActionBarWidthKey, playerActionBarFollowsTimelineKey)

internal val clipAndLyricsAppearanceKeys = setOf(videoSubtitleSizeKey, videoSubtitleBackgroundKey, autoHideVideoButtonsKey, autoHideLyricsButtonsKey)

internal val coverDimmingKeys = setOf(
    visualizerCoverDimmingOpacityKey, lyricsCoverDimmingEnabledKey, lyricsCoverDimmingOpacityKey,
)

/** Feature compatibility is independent of the portable document schema. */
internal fun themeAppearanceFeatureMinimumVersionCode(settings: Map<ThemeCategory, ThemeSettings>): Int {
    val pureBlack = if (settings[ThemeCategory.COLORS]?.plain?.get(colorPaletteModeKey) == ColorPaletteMode.PureBlack.name)
        ThemePureBlackMinimumVersionCode else 0
    val alwaysShowShapes = if (settings[ThemeCategory.PLAYER_AND_QUEUE]?.plain?.containsKey(m3eAlwaysShowShapesKey) == true)
        ThemeM3eAlwaysShowShapesMinimumVersionCode else 0
    val customToolbars = if (settings[ThemeCategory.NAVIGATION]?.plain?.keys?.hasCustomToolbarSettings() == true)
        ThemeCustomToolbarsMinimumVersionCode else 0
    val burgerShortcuts = if (settings[ThemeCategory.NAVIGATION]?.plain?.hasBurgerMenuShortcuts() == true)
        ThemeBurgerMenuShortcutsMinimumVersionCode else 0
    val sparseActionSpacing = if (settings[ThemeCategory.PLAYER_AND_QUEUE]?.plain?.containsKey(actionspacedevenlyKey) == true)
        SPARSE_BOTTOM_ACTION_SPACING_MINIMUM_VERSION_CODE else 0
    val actionBarWidth = if (settings[ThemeCategory.PLAYER_AND_QUEUE]?.plain?.keys?.any(playerActionBarWidthKeys::contains) == true)
        PLAYER_ACTION_BAR_WIDTH_MINIMUM_VERSION_CODE else 0
    return maxOf(pureBlack, alwaysShowShapes, customToolbars, burgerShortcuts, sparseActionSpacing, actionBarWidth)
}

internal fun themeAppearancePublicationMinimumVersionCode(source: String): Int {
    val schema = requireNotNull(themeAppearanceSchema(Json.parseToJsonElement(source) as JsonObject))
    val schemaMinimum = themeSchemaMinimumVersionCode(schema)
    return maxOf(schemaMinimum, themeAppearanceFeatureMinimumVersionCode(parseThemeAppearance(source, allowEmptyCategories = true)))
}

internal val systemBarGlassAreas = setOf(GlassArea.SystemStatusBar, GlassArea.SystemNavigationBar, GlassArea.TopBar)

internal fun usesSystemBarGlass(glass: Map<String, *>) = systemBarGlassAreas.any { area ->
    val mode = glass[area.preferenceKey]
    val default = if (area == GlassArea.TopBar) GlassAreaMode.GlassAndContour else GlassAreaMode.Disabled
    mode != null && mode != default.name
}

internal fun themeAppearanceSchemaFor(
    versionCode: Int,
    preferences: Map<String, *> = emptyMap<String, Any>(),
    glass: Map<String, *> = emptyMap<String, Any>(),
): Int = when {
    versionCode >= ThemeAppearanceV3MinimumVersionCode || usesSystemBarGlass(glass) ||
        preferences[backgroundProgressKey] == BackgroundProgress.MiniPlayerLine.name ||
        playbackFadeAudioDurationKey in preferences || qualityAndScrollKeys.any(preferences::containsKey) ||
        playerActionBarTopSlotsKey in preferences ||
        preferences[playerActionBarBottomAudioVideoKey] == true ||
        preferences[actionspacedevenlyKey] is Boolean ||
        showQuickAccessKey in preferences || showHomeHistoryKey in preferences ||
        showHistoryPlaylistKey in preferences || homeSongsHistoryToolbarOrderKey in preferences ||
        homeSongsHistorySortMenuOrderKey in preferences ||
        preferences.keys.any { it.startsWith("history_ts_") || it.startsWith("history_sort_") } ||
        listOf(showHistoryAlbumsKey, showHistoryArtistsKey, showHistoryPlaylistsKey).any(preferences::containsKey) ||
        listOf(homeSongsOrderKey, homeAlbumsOrderKey, homeArtistsOrderKey, homePlaylistsOrderKey).any { key ->
            (preferences[key] as? String)?.contains("\"history\"") == true
        } ||
        (preferences[quickPicksSectionOrderKey] as? String)?.let { order ->
            listOf("quick_access", "history").any { id -> order.contains("\"$id\"") }
        } == true ||
        playerActionBarWidthKeys.any(preferences::containsKey) ||
        clipAndLyricsAppearanceKeys.any(preferences::containsKey) ||
        coverDimmingKeys.any(preferences::containsKey) ||
        preferences[showMiniPlayerSmartShuffleKey] is Boolean ||
        preferences[showButtonPlayerSmartShuffleKey] is Boolean ||
        listOf(miniPlayerButtonOrderKey, playerActionBarButtonOrderKey).any { key ->
            (preferences[key] as? String)?.let(DockToolbarPreferences::parseOrder)?.contains("smart_shuffle") == true
        } || hasV3ToolbarSettings(preferences) -> ThemeAppearanceV3
    versionCode >= ThemeAppearanceV2MinimumVersionCode -> ThemeAppearanceV2
    else -> 1
}

internal fun themeSchemaMinimumVersionCode(schema: Int): Int = when (schema) {
    ThemeAppearanceV3 -> ThemeAppearanceV3MinimumVersionCode
    ThemeAppearanceV2 -> ThemeAppearanceV2MinimumVersionCode
    else -> FirstThemeStoreVersionCode
}
