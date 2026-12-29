@file:JvmName("ThemePreviewFormatKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.settings.components.appearance.preview.format

import java.util.Locale
import androidx.compose.ui.graphics.Color
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import app.n_zik.android.app.navigation.header.DefaultChromeCollapseDp
import app.n_zik.android.app.navigation.options.HomeScreenTabs
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.options.NavigationBarType
import app.n_zik.android.app.navigation.options.SearchDisplayOrder
import app.n_zik.android.data.settings.DefaultColorPaletteMode
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.albumSwipeLeftActionKey
import app.n_zik.android.data.settings.albumSwipeRightActionKey
import app.n_zik.android.data.settings.applyFontPaddingKey
import app.n_zik.android.data.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.data.settings.chromeCollapseDistanceKey
import app.n_zik.android.data.settings.clickOnLyricsTextKey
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
import app.n_zik.android.data.settings.disableNavigationBackStackKey
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.floatActionIconOffsetXkey
import app.n_zik.android.data.settings.floatActionIconOffsetYkey
import app.n_zik.android.data.settings.fontTypeKey
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.homeTabsOrderKey
import app.n_zik.android.data.settings.indexNavigationTabKey
import app.n_zik.android.data.settings.isSwipeToActionEnabledKey
import app.n_zik.android.data.settings.karaokeRespectAgentPositionKey
import app.n_zik.android.data.settings.landscapeControlsKey
import app.n_zik.android.data.settings.lyricsAlignmentKey
import app.n_zik.android.data.settings.lyricsBackgroundKey
import app.n_zik.android.data.settings.lyricsColorKey
import app.n_zik.android.data.settings.lyricsCoverDimmingEnabledKey
import app.n_zik.android.data.settings.lyricsCoverDimmingOpacityKey
import app.n_zik.android.data.settings.lyricsCustomColorKey
import app.n_zik.android.data.settings.lyricsFontSizeKey
import app.n_zik.android.data.settings.lyricsHighlightKey
import app.n_zik.android.data.settings.lyricsIntervalIndicatorKey
import app.n_zik.android.data.settings.lyricsOutlineKey
import app.n_zik.android.data.settings.lyricsSizeAnimateKey
import app.n_zik.android.data.settings.lyricsSizeKey
import app.n_zik.android.data.settings.lyricsSizeLKey
import app.n_zik.android.data.settings.lyricsTypeKey
import app.n_zik.android.data.settings.m3eAlwaysShowShapesKey
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.miniPlayerQualityKey
import app.n_zik.android.data.settings.multiFloatActionIconOffsetXkey
import app.n_zik.android.data.settings.multiFloatActionIconOffsetYkey
import app.n_zik.android.data.settings.navigationBarPositionKey
import app.n_zik.android.data.settings.navigationBarTypeKey
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.playerEnableLyricsPopupMessageKey
import app.n_zik.android.data.settings.playerMenuQualityKey
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.data.settings.playerTimelineQualityKey
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.queueSwipeLeftActionKey
import app.n_zik.android.data.settings.queueSwipeRightActionKey
import app.n_zik.android.data.settings.rememberQueueScrollPositionKey
import app.n_zik.android.data.settings.rightToLeftInterfaceKey
import app.n_zik.android.data.settings.romanizationEnabledKey
import app.n_zik.android.data.settings.searchDisplayOrderKey
import app.n_zik.android.data.settings.showBackgroundLyricsKey
import app.n_zik.android.data.settings.showButtonPlayerMenuKey
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.data.settings.showFoldersOnDeviceKey
import app.n_zik.android.data.settings.showLyricsStateKey
import app.n_zik.android.data.settings.showSearchTabKey
import app.n_zik.android.data.settings.showSecondLineKey
import app.n_zik.android.data.settings.showStatsInNavbarKey
import app.n_zik.android.data.settings.showStatsListeningTimeKey
import app.n_zik.android.data.settings.showTopActionsBarKey
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.android.data.settings.uiRoundnessDpKey
import app.n_zik.android.data.settings.useSystemFontKey
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.DefaultLightColorPalette
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.feature.library.options.AlbumSwipeAction
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.player.components.actions.resolveLegacyPlayerActionBarTopSlots
import app.n_zik.android.feature.player.components.actions.resolvePlayerActionBarTopSlots
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.dialog.home.defaultHomeTabsOrder

internal enum class ThemeCategory { COLORS, PLAYER_AND_QUEUE, NAVIGATION, GLASS }
internal data object UseThemeDefault

internal data class ThemeSettings(val plain: Map<String, Any>, val glass: Map<String, Any> = emptyMap())

internal const val ThemeAppearanceV2 = 2
internal val qualityAndScrollKeys = setOf(
    chromeCollapseDistanceKey, miniPlayerQualityKey, playerMenuQualityKey, playerTimelineQualityKey,
)

internal const val ThemeAppearanceV3 = 3
internal const val ThemeAppearanceV3MinimumVersionCode = 101
internal const val ThemeAppearanceV2MinimumVersionCode = 99
internal const val ThemePureBlackMinimumVersionCode = 101
internal const val ThemeM3eAlwaysShowShapesMinimumVersionCode = 101
internal const val ThemeCustomToolbarsMinimumVersionCode = 101
internal const val ThemeBurgerMenuShortcutsMinimumVersionCode = 101
internal fun parseThemeAppearance(source: String): Map<ThemeCategory, ThemeSettings> =
    parseThemeAppearance(source, allowEmptyCategories = false)

internal fun themeAppearanceSchema(root: JsonObject): Int? {
    val version = root["schemaVersion"] as? JsonPrimitive
    val numericVersion = version?.takeUnless { it.isString }?.content
        ?.takeIf(String::isJsonNumber)?.toBigDecimalOrNull()
    return (1..ThemeAppearanceV3).firstOrNull { numericVersion?.compareTo(it.toBigDecimal()) == 0 }
}

internal fun parseThemeAppearance(
    source: String,
    allowEmptyCategories: Boolean,
    advertisedMinVersionCode: Int? = null,
    validateFeatureCompatibility: Boolean = true,
): Map<ThemeCategory, ThemeSettings> {
    val root = Json.parseToJsonElement(source) as? JsonObject ?: error("Invalid theme document")
    val schemaVersion = themeAppearanceSchema(root)
    require(root.keys == setOf("schemaVersion", "categories") && schemaVersion != null) {
        "Unsupported theme schema"
    }
    val schemaMinimum = themeSchemaMinimumVersionCode(schemaVersion)
    require(schemaVersion == 1 || advertisedMinVersionCode == null || advertisedMinVersionCode >= schemaMinimum) {
        "Theme appearance V$schemaVersion requires Android version code $schemaMinimum"
    }
    val categories = root["categories"] as? JsonObject ?: error("Invalid theme categories")
    require(allowEmptyCategories || categories.isNotEmpty()) { "The theme contains no categories" }
    val settings = categories.map { (name, content) ->
        val fields = ImportThemeFields(content, schemaVersion)
        val category = ThemeCategory.entries.firstOrNull { it.wireKey == name }
            ?: error("Unknown theme category $name")
        category to fields.readCategory(category, schemaVersion)
    }.toMap()
    val featureMinimum = themeAppearanceFeatureMinimumVersionCode(settings)
    require(featureMinimum == 0 || schemaVersion >= ThemeAppearanceV2) {
        "Pure Black mode requires theme appearance V2"
    }
    if (validateFeatureCompatibility && advertisedMinVersionCode != null && featureMinimum > 0) {
        require(advertisedMinVersionCode >= featureMinimum) {
            val feature = when {
                settings[ThemeCategory.NAVIGATION]?.plain?.keys?.hasCustomToolbarSettings() == true -> "Custom toolbars"
                settings[ThemeCategory.NAVIGATION]?.plain?.hasBurgerMenuShortcuts() == true -> "Burger menu shortcuts"
                settings[ThemeCategory.PLAYER_AND_QUEUE]?.plain?.containsKey(m3eAlwaysShowShapesKey) == true -> "Always Show M3E Shapes"
                settings[ThemeCategory.PLAYER_AND_QUEUE]?.plain?.keys?.any(playerActionBarWidthKeys::contains) == true -> "Player action bar width"
                else -> "Pure Black mode"
            }
            "$feature requires Android version code $featureMinimum"
        }
    }
    return settings
}

internal fun encodeThemeAppearance(
    plain: Map<String, *>,
    glass: Map<String, *>,
    defaultGlassQuality: GlassQuality = GlassQuality.Balanced,
    schemaVersion: Int = 1,
): String =
    buildJsonObject {
        validateAppearanceOptions(plain, glass, schemaVersion)
        validatePlayerOptions(plain, schemaVersion)
        val navigationPreferences = plain.withoutDefaultBurgerMenuShortcuts()
        validateLegacyAppearance(plain, navigationPreferences, schemaVersion)
        put("schemaVersion", schemaVersion)
        put("categories", buildJsonObject {
            ThemeCategory.entries.forEach { category ->
                val fields = ExportThemeFields(when (category) {
                    ThemeCategory.GLASS -> portableGlassPreferences(glass, defaultGlassQuality) + plain
                    ThemeCategory.COLORS -> exportColorPreferences(plain)
                    ThemeCategory.NAVIGATION -> navigationPreferences
                    ThemeCategory.PLAYER_AND_QUEUE -> exportPlayerPreferences(plain, schemaVersion)
                })
                fields.fields(category, schemaVersion)
                put(category.wireKey, JsonObject(fields.values))
            }
        })
    }.toString()

internal fun portablePlayerTopSlots(preferences: Map<String, *>): String {
    val configured = preferences[playerActionBarTopSlotsKey] as? String
    val surface = ToolbarSurface.PLAYER_TOP
    val slots = if (configured.isNullOrBlank()) {
        resolveLegacyPlayerActionBarTopSlots(
            order = (preferences[surface.orderKey] as? String).orEmpty(),
            showTopBar = preferences[showTopActionsBarKey] != false,
            showAudioVideo = preferences[surface.visibilityKey(ToolbarAction.AUDIO_VIDEO)] != false,
            showBottomMenu = preferences[showButtonPlayerMenuKey] == true,
        )
    } else resolvePlayerActionBarTopSlots(configured)
    return JsonArray(slots.map(::JsonPrimitive)).toString()
}

internal fun ThemeFields.legacyHomeToolbarVisibility(list: PortableControlList): Map<String, Boolean> =
    (this as? ExportThemeFields)?.homeToolbarVisibility(list).orEmpty()

internal fun ThemeFields.acceptsPortableKey(key: String): Boolean =
    this !is ExportThemeFields || hasPreference(key)

internal fun selectThemeAppearanceCategories(source: String, included: Set<ThemeCategory>): String {
    val root = Json.parseToJsonElement(source) as JsonObject
    val categories = root.getValue("categories") as JsonObject
    val keys = included.map(ThemeCategory::wireKey).toSet()
    return JsonObject(root + ("categories" to JsonObject(categories.filterKeys { it in keys }))).toString()
}

private val ThemeCategory.wireKey: String get() = when (this) {
    ThemeCategory.COLORS -> "colors"
    ThemeCategory.PLAYER_AND_QUEUE -> "playerAndQueue"
    ThemeCategory.NAVIGATION -> "navigation"
    ThemeCategory.GLASS -> "glass"
}

private fun ThemeFields.fields(category: ThemeCategory, schemaVersion: Int) {
    when (category) {
        ThemeCategory.COLORS -> {
            option<ColorPaletteName>("palette", colorPaletteNameKey, ColorPaletteName.Dynamic)
            option<ColorPaletteMode>("mode", colorPaletteModeKey, DefaultColorPaletteMode)
            optional("respectThemeBrightness") { flag("respectThemeBrightness", dynamicThemeRespectBrightnessKey, false) }
            optional("customAccent") { integer("customAccent", customColorKey, Color.Green.hashCode()) }
            optional("customLight") {
                group("customLight") {
                    integer("background0", customThemeLight_Background0Key, DefaultLightColorPalette.background0.hashCode())
                    integer("background1", customThemeLight_Background1Key, DefaultLightColorPalette.background1.hashCode())
                    integer("background2", customThemeLight_Background2Key, DefaultLightColorPalette.background2.hashCode())
                    integer("background3", customThemeLight_Background3Key, DefaultLightColorPalette.background3.hashCode())
                    integer("background4", customThemeLight_Background4Key, DefaultLightColorPalette.background4.hashCode())
                    integer("text", customThemeLight_TextKey, DefaultLightColorPalette.text.hashCode())
                    integer("textSecondary", customThemeLight_textSecondaryKey, DefaultLightColorPalette.textSecondary.hashCode())
                    integer("textDisabled", customThemeLight_textDisabledKey, DefaultLightColorPalette.textDisabled.hashCode())
                    integer("iconButtonPlayer", customThemeLight_iconButtonPlayerKey, DefaultLightColorPalette.iconButtonPlayer.hashCode())
                    integer("accent", customThemeLight_accentKey, DefaultLightColorPalette.accent.hashCode())
                }
            }
            optional("customDark") {
                group("customDark") {
                    integer("background0", customThemeDark_Background0Key, DefaultDarkColorPalette.background0.hashCode())
                    integer("background1", customThemeDark_Background1Key, DefaultDarkColorPalette.background1.hashCode())
                    integer("background2", customThemeDark_Background2Key, DefaultDarkColorPalette.background2.hashCode())
                    integer("background3", customThemeDark_Background3Key, DefaultDarkColorPalette.background3.hashCode())
                    integer("background4", customThemeDark_Background4Key, DefaultDarkColorPalette.background4.hashCode())
                    integer("text", customThemeDark_TextKey, DefaultDarkColorPalette.text.hashCode())
                    integer("textSecondary", customThemeDark_textSecondaryKey, DefaultDarkColorPalette.textSecondary.hashCode())
                    integer("textDisabled", customThemeDark_textDisabledKey, DefaultDarkColorPalette.textDisabled.hashCode())
                    integer("iconButtonPlayer", customThemeDark_iconButtonPlayerKey, DefaultDarkColorPalette.iconButtonPlayer.hashCode())
                    integer("accent", customThemeDark_accentKey, DefaultDarkColorPalette.accent.hashCode())
                }
            }
        }
        ThemeCategory.PLAYER_AND_QUEUE -> player(schemaVersion)
        ThemeCategory.NAVIGATION -> {
            if (schemaVersion >= ThemeAppearanceV3) optional("collapseDistanceDp") {
                integer("collapseDistanceDp", chromeCollapseDistanceKey, DefaultChromeCollapseDp)
            }
            option<NavigationBarPosition>("position", navigationBarPositionKey, NavigationBarPosition.BottomFloating)
            option<NavigationBarType>("labels", navigationBarTypeKey, NavigationBarType.IconOnly)
            optional("disableBackStack") { flag("disableBackStack", disableNavigationBackStackKey, false) }
            optional("rememberQueueScroll") { flag("rememberQueueScroll", rememberQueueScrollPositionKey, true) }
            optional("swipeActionsEnabled") { flag("swipeActionsEnabled", isSwipeToActionEnabledKey, true) }
            optional("defaultTab") { option<HomeScreenTabs>("defaultTab", indexNavigationTabKey, HomeScreenTabs.Default) }
            optional("queueSwipeLeft") { option<QueueSwipeAction>("queueSwipeLeft", queueSwipeLeftActionKey, QueueSwipeAction.RemoveFromQueue) }
            optional("queueSwipeRight") { option<QueueSwipeAction>("queueSwipeRight", queueSwipeRightActionKey, QueueSwipeAction.PlayNext) }
            optional("playlistSwipeLeft") { option<PlaylistSwipeAction>("playlistSwipeLeft", playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite) }
            optional("playlistSwipeRight") { option<PlaylistSwipeAction>("playlistSwipeRight", playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext) }
            optional("albumSwipeLeft") { option<AlbumSwipeAction>("albumSwipeLeft", albumSwipeLeftActionKey, AlbumSwipeAction.PlayNext) }
            optional("albumSwipeRight") { option<AlbumSwipeAction>("albumSwipeRight", albumSwipeRightActionKey, AlbumSwipeAction.Bookmark) }
            homeLayouts(schemaVersion)
            toolbars(schemaVersion)
            portableBurgerMenu(schemaVersion)
            optional("homeTabs") {
                group("homeTabs") {
                    order("order", homeTabsOrderKey, homeTabIds)
                    homeTabIds.filterNot { it == "quickpicks" }.forEach { id ->
                        flag(id, "hometab_${id}_enabled", true)
                    }
                }
            }
            optional("showSearchTab") { flag("showSearchTab", showSearchTabKey, false) }
            optional("showStatsTab") { flag("showStatsTab", showStatsInNavbarKey, false) }
            optional("homeArtistItemSize") { option("homeArtistItemSize", Preference.HOME_ARTIST_ITEM_SIZE) }
            optional("homeAlbumItemSize") { option("homeAlbumItemSize", Preference.HOME_ALBUM_ITEM_SIZE) }
            optional("homeLibraryItemSize") { option("homeLibraryItemSize", Preference.HOME_LIBRARY_ITEM_SIZE) }
            if (schemaVersion >= ThemeAppearanceV3) {
                optional("homeSongsItemSize") { option("homeSongsItemSize", Preference.HOME_SONGS_ITEM_SIZE) }
                optional("homeSongsDisplay") { option("homeSongsDisplay", Preference.HOME_SONGS_DISPLAY) }
                optional("homeArtistDisplay") { option("homeArtistDisplay", Preference.HOME_ARTIST_DISPLAY) }
                optional("homeAlbumDisplay") { option("homeAlbumDisplay", Preference.HOME_ALBUM_DISPLAY) }
                optional("homeLibraryDisplay") { option("homeLibraryDisplay", Preference.HOME_LIBRARY_DISPLAY) }
                optional("queueDisplay") { option("queueDisplay", Preference.QUEUE_DISPLAY) }
                for (key in Preference.SEARCH_DISPLAYS) {
                    // Without a saved preset the legacy grid mask is authoritative.
                    if (acceptsPortableKey(key.key)) optional(key.key) { option(key.key, key) }
                }
            }
            optional("searchGridLayouts") {
                val layout = Preference.SEARCH_RESULT_GRID_STATES
                layoutMask("searchGridLayouts", layout.key, layout.default)
            }
            optional("showOnDeviceFolders") { flag("showOnDeviceFolders", showFoldersOnDeviceKey, true) }
            optional("showListeningTimeInStatistics") { flag("showListeningTimeInStatistics", showStatsListeningTimeKey, true) }
            optional("floatingActionX") { number("floatingActionX", floatActionIconOffsetXkey, -16384.0..16384.0, 0f) }
            optional("floatingActionY") { number("floatingActionY", floatActionIconOffsetYkey, -16384.0..16384.0, 0f) }
            optional("multiFloatingActionX") { number("multiFloatingActionX", multiFloatActionIconOffsetXkey, -16384.0..16384.0, 0f) }
            optional("multiFloatingActionY") { number("multiFloatingActionY", multiFloatActionIconOffsetYkey, -16384.0..16384.0, 0f) }
            optional("enableQuickPicks") { flag("enableQuickPicks", enableQuickPicksPageKey, true) }
            optional("rightToLeft") { flag("rightToLeft", rightToLeftInterfaceKey, false) }
            optional("playerPosition") { option<PlayerPosition>("playerPosition", playerPositionKey, PlayerPosition.Bottom) }
            optional("menuStyle") { option<MenuStyle>("menuStyle", menuStyleKey, MenuStyle.List) }
            optional("transitionEffect") { option<TransitionEffect>("transitionEffect", transitionEffectKey, TransitionEffect.Fade) }
            optional("searchDisplayOrder") { option<SearchDisplayOrder>("searchDisplayOrder", searchDisplayOrderKey, SearchDisplayOrder.SuggestionsFirst) }
            optional("uiRoundnessDp") { number("uiRoundnessDp", uiRoundnessDpKey, 0.0..48.0, 25f) }
            optional("artistRoundnessDp") { number("artistRoundnessDp", artistThumbnailRoundnessDpKey, 0.0..48.0, 48f) }
            if (this !is ImportThemeFields || has("font")) option<FontType>("font", fontTypeKey, FontType.Rubik)
            if (this !is ImportThemeFields || has("useSystemFont")) flag("useSystemFont", useSystemFontKey, false)
            if (this !is ImportThemeFields || has("applyFontPadding")) flag("applyFontPadding", applyFontPaddingKey, false)
            if (this !is ImportThemeFields || has("hideStatusBar")) flag("hideStatusBar", hideStatusBarKey, false)
            if (this !is ImportThemeFields || has("showFloatingSearch")) flag("showFloatingSearch", showFloatingIconKey, false)
        }
        ThemeCategory.GLASS -> glass(schemaVersion)
    }
}

private fun ImportThemeFields.readCategory(category: ThemeCategory, schemaVersion: Int): ThemeSettings {
    fields(category, schemaVersion)
    val settings = result()
    if (category == ThemeCategory.PLAYER_AND_QUEUE) validateSubtitleSize(settings)
    return if (category == ThemeCategory.GLASS) {
        ThemeSettings(plain = mapOf(glassEnabledKey to settings.getValue(glassEnabledKey)), glass = settings - glassEnabledKey)
    } else ThemeSettings(plain = settings)
}

private val homeTabIds get() = defaultHomeTabsOrder.toSet()
internal val portableLyricsKeys: Set<String> = setOf(
    lyricsColorKey, lyricsCustomColorKey, lyricsFontSizeKey, lyricsSizeKey, lyricsSizeLKey, lyricsOutlineKey,
    showLyricsStateKey, clickOnLyricsTextKey, playerEnableLyricsPopupMessageKey, lyricsAlignmentKey, lyricsHighlightKey, lyricsBackgroundKey, lyricsTypeKey, lyricsSizeAnimateKey,
    showBackgroundLyricsKey, lyricsIntervalIndicatorKey,
    landscapeControlsKey, romanizationEnabledKey, showSecondLineKey, karaokeRespectAgentPositionKey,
    lyricsCoverDimmingEnabledKey, lyricsCoverDimmingOpacityKey,
)

internal inline fun ThemeFields.optional(field: String, block: () -> Unit) {
    if (this !is ImportThemeFields || has(field)) block()
}

internal interface ThemeFields {
    fun flag(field: String, key: String, default: Boolean)
    fun number(field: String, key: String, range: ClosedFloatingPointRange<Double>, default: Float, allowDefault: Boolean = false)
    fun option(field: String, key: String, default: String, values: Set<String>)
    fun layoutMask(field: String, key: String, default: String)
    fun integer(field: String, key: String, default: Int)
    fun order(field: String, key: String, allowedIds: Set<String>? = null, repeats: Map<String, Int> = emptyMap())
    fun group(field: String, block: ThemeFields.() -> Unit)
}

internal val themeSettingNames: Map<String, String> get() = themeSettingMetadata.first
internal val portablePlainSettingTypes: Map<String, String> get() = themeSettingMetadata.second

private val themeSettingMetadata by lazy {
    collectThemeSettingMetadata { category, schema -> fields(category, schema) }
}

internal inline fun <reified T : Enum<T>> ThemeFields.option(
    field: String, key: String, default: T, excluded: Set<T> = emptySet(),
) = option(field, key, default.name, enumValues<T>().filterNot { it in excluded }.map { it.name }.toSet())

private inline fun <reified T : Enum<T>> ThemeFields.option(field: String, preference: Preference.Key<T>) =
    option(field, preference.key, preference.default)

private val camelBoundary = Regex("([a-z0-9])([A-Z])|([A-Z])([A-Z][a-z])")
private val jsonNumber = Regex("-?(?:0|[1-9][0-9]*)(?:[.][0-9]+)?(?:[eE][+-]?[0-9]+)?")

internal fun String.isJsonNumber(): Boolean = jsonNumber.matches(this)

internal fun wireName(name: String): String =
    camelBoundary.replace(name) { match ->
        val (_, lower, upper, acronym, next) = match.groupValues
        if (lower.isNotEmpty()) "$lower-$upper" else "$acronym-$next"
    }.lowercase(Locale.ROOT)

private fun validateAppearanceOptions(
    plain: Map<String, *>,
    glass: Map<String, *>,
    schemaVersion: Int,
) {
    require(schemaVersion in 1..ThemeAppearanceV3)
    require(schemaVersion >= ThemeAppearanceV3 || qualityAndScrollKeys.none(plain::containsKey)) {
        "Audio quality display and scroll distance require theme appearance V3"
    }
    require(schemaVersion >= ThemeAppearanceV3 || playbackFadeAudioDurationKey !in plain) {
        "Pause and resume fade requires theme appearance V3"
    }
    require(schemaVersion >= ThemeAppearanceV3 || !usesSystemBarGlass(glass)) {
        "System bar glass requires theme appearance V3"
    }
    require(schemaVersion >= ThemeAppearanceV3 || clipAndLyricsAppearanceKeys.none(plain::containsKey)) {
        "Overlay appearance requires theme appearance V3"
    }
    validateSubtitleSize(plain)
}

private fun validatePlayerOptions(plain: Map<String, *>, schemaVersion: Int) {
    require(schemaVersion == ThemeAppearanceV3 ||
        (playerActionBarTopSlotsKey !in plain && plain[playerActionBarBottomAudioVideoKey] != true)
    ) {
        "Player top action slots require theme appearance V3"
    }
    require(schemaVersion >= ThemeAppearanceV3 || coverDimmingKeys.none(plain::containsKey)) {
        "Cover dimming settings require theme appearance V3"
    }
    require(schemaVersion >= ThemeAppearanceV3 || !hasV3ToolbarSettings(plain)) {
        "Selected toolbar actions require theme appearance V3"
    }
    require(schemaVersion >= ThemeAppearanceV3 || playerActionBarWidthKeys.none(plain::containsKey)) {
        "Player action bar width requires theme appearance V3"
    }
}

private fun validateLegacyAppearance(
    plain: Map<String, *>,
    navigationPreferences: Map<String, *>,
    schemaVersion: Int,
) {
    require(schemaVersion >= ThemeAppearanceV2 || plain[colorPaletteModeKey] != ColorPaletteMode.PureBlack.name) {
        "Pure Black mode requires theme appearance V2"
    }
    require(schemaVersion >= ThemeAppearanceV2 || m3eAlwaysShowShapesKey !in plain) {
        "Always Show M3E Shapes requires theme appearance V2"
    }
    require(schemaVersion >= ThemeAppearanceV2 || !plain.keys.hasCustomToolbarSettings()) {
        "Custom toolbars require theme appearance V2"
    }
    require(schemaVersion >= ThemeAppearanceV2 || !navigationPreferences.hasBurgerMenuShortcuts()) {
        "Burger menu shortcuts require theme appearance V2"
    }
}

private fun exportColorPreferences(plain: Map<String, *>): Map<String, *> {
    val palette = ColorPaletteName.entries.firstOrNull { it.name == plain[colorPaletteNameKey] }
    return if (palette?.isAlwaysDark == true) plain + (colorPaletteModeKey to ColorPaletteMode.Dark.name)
    else plain
}

private fun exportPlayerPreferences(plain: Map<String, *>, schemaVersion: Int): Map<String, *> {
    if (schemaVersion < ThemeAppearanceV3) return plain
    return buildMap {
        putAll(plain)
        put(playerActionBarTopSlotsKey, portablePlayerTopSlots(plain))
        if (playerActionBarBottomAudioVideoKey !in plain &&
            playerActionBarTopSlotsKey !in plain && plain[showTopActionsBarKey] == false
        ) {
            val surface = ToolbarSurface.PLAYER_TOP
            val videoEnabled = plain[surface.visibilityKey(ToolbarAction.AUDIO_VIDEO)] != false
            put(playerActionBarBottomAudioVideoKey, videoEnabled)
        }
    }
}
