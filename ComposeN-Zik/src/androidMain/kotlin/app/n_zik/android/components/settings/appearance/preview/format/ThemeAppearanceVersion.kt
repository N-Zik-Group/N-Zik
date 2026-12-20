@file:JvmName("ThemePreviewFormatKt")
@file:JvmMultifileClass

package app.n_zik.android.components.settings.appearance.preview.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

import app.n_zik.android.components.ui.screens.home.feed.sections.showHomeHistoryKey
import app.n_zik.android.components.ui.screens.home.feed.sections.showQuickAccessKey
import app.n_zik.android.utils.homeSongsHistorySortMenuOrderKey
import app.n_zik.android.utils.homeSongsHistoryToolbarOrderKey
import app.n_zik.android.utils.homeSongsOrderKey
import app.n_zik.android.utils.quickPicksSectionOrderKey
import app.n_zik.android.utils.showHistoryAlbumsKey
import app.n_zik.android.utils.showHistoryArtistsKey
import app.n_zik.android.utils.showHistoryPlaylistsKey
import app.n_zik.android.utils.homeAlbumsOrderKey
import app.n_zik.android.utils.homeArtistsOrderKey
import app.n_zik.android.utils.homePlaylistsOrderKey
import app.n_zik.android.utils.showHistoryPlaylistKey
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.navigation.dock.DockToolbarPreferences
import app.n_zik.android.enums.BackgroundProgress
import app.n_zik.android.utils.backgroundProgressKey
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.utils.actionspacedevenlyKey
import app.n_zik.android.utils.m3eAlwaysShowShapesKey
import app.n_zik.android.utils.lyricsCoverDimmingEnabledKey
import app.n_zik.android.utils.lyricsCoverDimmingOpacityKey
import app.n_zik.android.utils.videoSubtitleBackgroundKey
import app.n_zik.android.utils.autoHideLyricsButtonsKey
import app.n_zik.android.utils.autoHideVideoButtonsKey
import app.n_zik.android.utils.videoSubtitleSizeKey
import app.n_zik.android.utils.visualizerCoverDimmingOpacityKey
import app.n_zik.android.utils.colorPaletteModeKey
import app.n_zik.android.utils.miniPlayerButtonOrderKey
import app.n_zik.android.utils.playerActionBarButtonOrderKey
import app.n_zik.android.utils.playerActionBarFollowsTimelineKey
import app.n_zik.android.utils.playerActionBarWidthKey
import app.n_zik.android.utils.showMiniPlayerSmartShuffleKey
import app.n_zik.android.utils.showButtonPlayerSmartShuffleKey
import app.n_zik.android.themed.n_zik.screen.player.playerActionBarBottomAudioVideoKey
import app.n_zik.android.themed.n_zik.screen.player.playerActionBarTopSlotsKey
import app.n_zik.android.components.settings.appearance.preview.store.FirstThemeStoreVersionCode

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
