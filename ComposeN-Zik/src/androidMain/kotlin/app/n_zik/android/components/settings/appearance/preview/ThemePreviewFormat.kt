package app.n_zik.android.components.settings.appearance.preview

import java.util.Locale

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

import app.n_zik.android.components.dialog.settings.defaultHomeTabsOrder
import app.n_zik.android.components.dialog.settings.readHomeToolbar
import app.n_zik.android.components.navigation.dock.DockToolbarPreferences
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassQuality
import app.n_zik.android.components.glass.glassAmountKey
import app.n_zik.android.components.glass.glassBlurKey
import app.n_zik.android.components.glass.glassCustomColorKey
import app.n_zik.android.components.glass.glassDepthEffectKey
import app.n_zik.android.components.glass.glassDepthKey
import app.n_zik.android.components.glass.glassDialogDimmingKey
import app.n_zik.android.components.glass.glassDispersionKey
import app.n_zik.android.components.glass.glassEnabledKey
import app.n_zik.android.components.glass.glassFilmKey
import app.n_zik.android.components.glass.glassIndicatorOpacityKey
import app.n_zik.android.components.glass.glassJellyEnabledKey
import app.n_zik.android.components.glass.glassJellyIntensityKey
import app.n_zik.android.components.glass.glassMenuDimmingKey
import app.n_zik.android.components.glass.glassOptimizationEnabledKey
import app.n_zik.android.components.glass.glassQualityKey
import app.n_zik.android.components.glass.glassRimKey
import app.n_zik.android.components.glass.glassRippleEnabledKey
import app.n_zik.android.components.glass.glassRippleIntensityKey
import app.n_zik.android.components.glass.glassRippleSizeKey
import app.n_zik.android.components.glass.glassSettingsFromPreferences
import app.n_zik.android.components.glass.glassTintSourceKey
import app.n_zik.android.components.glass.glassTintStrengthKey
import app.n_zik.android.components.glass.glassVibrancyKey
import app.n_zik.android.components.glass.mode
import app.n_zik.android.components.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.enums.AlbumSwipeAction
import app.n_zik.android.core.settings.DefaultColorPaletteMode
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.enums.ColorPaletteName
import app.n_zik.android.enums.FontType
import app.n_zik.android.enums.HomeScreenTabs
import app.n_zik.android.enums.MenuStyle
import app.n_zik.android.enums.NavigationBarPosition
import app.n_zik.android.enums.NavigationBarType
import app.n_zik.android.enums.PlayerPosition
import app.n_zik.android.enums.PlaylistSwipeAction
import app.n_zik.android.enums.QueueSwipeAction
import app.n_zik.android.enums.SearchDisplayOrder
import app.n_zik.android.enums.TransitionEffect
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.DefaultLightColorPalette
import app.n_zik.android.utils.actionspacedevenlyKey
import app.n_zik.android.utils.albumSwipeLeftActionKey
import app.n_zik.android.utils.albumSwipeRightActionKey
import app.n_zik.android.utils.m3eAlwaysShowShapesKey
import app.n_zik.android.utils.applyFontPaddingKey
import app.n_zik.android.utils.artistThumbnailRoundnessDpKey
import app.n_zik.android.utils.lyricsCoverDimmingEnabledKey
import app.n_zik.android.utils.lyricsCoverDimmingOpacityKey
import app.n_zik.android.utils.visualizerCoverDimmingOpacityKey
import app.n_zik.android.utils.clickOnLyricsTextKey
import app.n_zik.android.utils.colorPaletteModeKey
import app.n_zik.android.utils.colorPaletteNameKey
import app.n_zik.android.utils.customColorKey
import app.n_zik.android.utils.customThemeDark_Background0Key
import app.n_zik.android.utils.customThemeDark_Background1Key
import app.n_zik.android.utils.customThemeDark_Background2Key
import app.n_zik.android.utils.customThemeDark_Background3Key
import app.n_zik.android.utils.customThemeDark_Background4Key
import app.n_zik.android.utils.customThemeDark_TextKey
import app.n_zik.android.utils.customThemeDark_accentKey
import app.n_zik.android.utils.customThemeDark_iconButtonPlayerKey
import app.n_zik.android.utils.customThemeDark_textDisabledKey
import app.n_zik.android.utils.customThemeDark_textSecondaryKey
import app.n_zik.android.utils.customThemeLight_Background0Key
import app.n_zik.android.utils.customThemeLight_Background1Key
import app.n_zik.android.utils.customThemeLight_Background2Key
import app.n_zik.android.utils.customThemeLight_Background3Key
import app.n_zik.android.utils.customThemeLight_Background4Key
import app.n_zik.android.utils.customThemeLight_TextKey
import app.n_zik.android.utils.customThemeLight_accentKey
import app.n_zik.android.utils.customThemeLight_iconButtonPlayerKey
import app.n_zik.android.utils.customThemeLight_textDisabledKey
import app.n_zik.android.utils.customThemeLight_textSecondaryKey
import app.n_zik.android.utils.disableNavigationBackStackKey
import app.n_zik.android.utils.enableQuickPicksPageKey
import app.n_zik.android.utils.fontTypeKey
import app.n_zik.android.utils.hideStatusBarKey
import app.n_zik.android.utils.homeTabsOrderKey
import app.n_zik.android.utils.indexNavigationTabKey
import app.n_zik.android.utils.isSwipeToActionEnabledKey
import app.n_zik.android.utils.karaokeRespectAgentPositionKey
import app.n_zik.android.utils.landscapeControlsKey
import app.n_zik.android.utils.lyricsAlignmentKey
import app.n_zik.android.utils.lyricsBackgroundKey
import app.n_zik.android.utils.lyricsColorKey
import app.n_zik.android.utils.lyricsCustomColorKey
import app.n_zik.android.utils.lyricsFontSizeKey
import app.n_zik.android.utils.lyricsHighlightKey
import app.n_zik.android.utils.lyricsIntervalIndicatorKey
import app.n_zik.android.utils.lyricsOutlineKey
import app.n_zik.android.utils.lyricsSizeAnimateKey
import app.n_zik.android.utils.lyricsSizeKey
import app.n_zik.android.utils.lyricsSizeLKey
import app.n_zik.android.utils.lyricsTypeKey
import app.n_zik.android.utils.menuStyleKey
import app.n_zik.android.utils.miniPlayerButtonOrderKey
import app.n_zik.android.utils.navigationBarPositionKey
import app.n_zik.android.utils.navigationBarTypeKey
import app.n_zik.android.utils.playerActionBarButtonOrderKey
import app.n_zik.android.utils.playerActionBarFollowsTimelineKey
import app.n_zik.android.utils.playerActionBarWidthKey
import app.n_zik.android.utils.playerEnableLyricsPopupMessageKey
import app.n_zik.android.utils.playerPositionKey
import app.n_zik.android.utils.playlistSwipeLeftActionKey
import app.n_zik.android.utils.playlistSwipeRightActionKey
import app.n_zik.android.utils.queueSwipeLeftActionKey
import app.n_zik.android.utils.queueSwipeRightActionKey
import app.n_zik.android.utils.rememberQueueScrollPositionKey
import app.n_zik.android.utils.rightToLeftInterfaceKey
import app.n_zik.android.utils.romanizationEnabledKey
import app.n_zik.android.utils.searchDisplayOrderKey
import app.n_zik.android.utils.showBackgroundLyricsKey
import app.n_zik.android.utils.showButtonPlayerMenuKey
import app.n_zik.android.utils.showFloatingIconKey
import app.n_zik.android.utils.showLyricsStateKey
import app.n_zik.android.utils.showMiniPlayerSmartShuffleKey
import app.n_zik.android.utils.showButtonPlayerSmartShuffleKey
import app.n_zik.android.utils.showSecondLineKey
import app.n_zik.android.utils.showTopActionsBarKey
import app.n_zik.android.utils.transitionEffectKey
import app.n_zik.android.utils.uiRoundnessDpKey
import app.n_zik.android.utils.useSystemFontKey
import app.n_zik.android.utils.showSearchTabKey
import app.n_zik.android.utils.showStatsInNavbarKey
import app.n_zik.android.utils.Preference
import app.n_zik.android.utils.showFoldersOnDeviceKey
import app.n_zik.android.utils.showStatsListeningTimeKey
import app.n_zik.android.utils.floatActionIconOffsetXkey
import app.n_zik.android.utils.floatActionIconOffsetYkey
import app.n_zik.android.utils.multiFloatActionIconOffsetXkey
import app.n_zik.android.utils.multiFloatActionIconOffsetYkey
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.components.settings.ui.ToolbarSurface
import app.n_zik.android.themed.n_zik.screen.player.defaultPlayerActionBarTopSlots
import app.n_zik.android.themed.n_zik.screen.player.playerActionBarBottomAudioVideoKey
import app.n_zik.android.themed.n_zik.screen.player.playerActionBarTopSlotsKey
import app.n_zik.android.themed.n_zik.screen.player.resolveLegacyPlayerActionBarTopSlots
import app.n_zik.android.themed.n_zik.screen.player.resolvePlayerActionBarTopSlots

internal enum class ThemeCategory { COLORS, PLAYER_AND_QUEUE, NAVIGATION, GLASS }
internal data object UseThemeDefault

internal data class ThemeSettings(val plain: Map<String, Any>, val glass: Map<String, Any> = emptyMap())

internal const val ThemeAppearanceV2 = 2
internal const val ThemeAppearanceV3 = 3
internal const val ThemeAppearanceV3MinimumVersionCode = 101
internal const val ThemeAppearanceV2MinimumVersionCode = 99
internal const val ThemePureBlackMinimumVersionCode = 101
internal const val ThemeM3eAlwaysShowShapesMinimumVersionCode = 101
internal const val ThemeCustomToolbarsMinimumVersionCode = 101
internal const val ThemeBurgerMenuShortcutsMinimumVersionCode = 101
private const val SPARSE_BOTTOM_ACTION_SPACING_MINIMUM_VERSION_CODE = 101
private const val PLAYER_ACTION_BAR_WIDTH_MINIMUM_VERSION_CODE = 101
private val playerActionBarWidthKeys = setOf(playerActionBarWidthKey, playerActionBarFollowsTimelineKey)

private val coverDimmingKeys = setOf(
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

internal fun themeAppearanceSchemaFor(
    versionCode: Int,
    preferences: Map<String, *> = emptyMap<String, Any>(),
): Int = when {
    versionCode >= ThemeAppearanceV3MinimumVersionCode || playerActionBarTopSlotsKey in preferences ||
        preferences[playerActionBarBottomAudioVideoKey] == true ||
        preferences[actionspacedevenlyKey] is Boolean ||
        playerActionBarWidthKeys.any(preferences::containsKey) ||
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

internal fun parseThemeAppearance(source: String): Map<ThemeCategory, ThemeSettings> =
    parseThemeAppearance(source, allowEmptyCategories = false)

internal fun themeAppearanceSchema(root: JsonObject): Int? {
    val version = root["schemaVersion"] as? JsonPrimitive
    val numericVersion = version?.takeUnless { it.isString }?.content
        ?.takeIf(jsonNumber::matches)?.toBigDecimalOrNull()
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
        require(schemaVersion in 1..ThemeAppearanceV3)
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
        val navigationPreferences = plain.withoutDefaultBurgerMenuShortcuts()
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
        put("schemaVersion", schemaVersion)
        put("categories", buildJsonObject {
            ThemeCategory.entries.forEach { category ->
                val fields = ExportThemeFields(when (category) {
                    ThemeCategory.GLASS -> portableGlassPreferences(glass, defaultGlassQuality) + plain
                    ThemeCategory.COLORS -> {
                        val palette = ColorPaletteName.entries.firstOrNull { it.name == plain[colorPaletteNameKey] }
                        if (palette?.isAlwaysDark == true) plain + (colorPaletteModeKey to ColorPaletteMode.Dark.name)
                        else plain
                    }
                    ThemeCategory.NAVIGATION -> navigationPreferences
                    ThemeCategory.PLAYER_AND_QUEUE -> if (schemaVersion >= ThemeAppearanceV3) {
                        buildMap {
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
                    } else plain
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

private fun portableGlassPreferences(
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

internal class ExportThemeFields(private val preferences: Map<String, *>) : ThemeFields {
    val values = mutableMapOf<String, JsonElement>()

    fun hasPreference(key: String): Boolean = key in preferences

    fun homeToolbarVisibility(list: PortableControlList): Map<String, Boolean> =
        list.readHomeToolbar(preferences).visibility

    override fun flag(field: String, key: String, default: Boolean) {
        values[field] = JsonPrimitive(preferences[key] as? Boolean ?: default)
    }

    override fun number(field: String, key: String, range: ClosedFloatingPointRange<Double>, default: Float, allowDefault: Boolean) {
        val stored = preferences[key] as? Number
        if (allowDefault && stored == null) {
            values[field] = JsonNull
            return
        }
        val value = stored?.toDouble() ?: default.toDouble()
        require(value in range) { "Number outside portable range for $field" }
        values[field] = JsonPrimitive(value)
    }

    override fun option(field: String, key: String, default: String, values: Set<String>) {
        val name = preferences[key] as? String ?: default
        require(name in values) { "Unsupported portable value for $field" }
        this.values[field] = JsonPrimitive(wireName(name))
    }

    override fun layoutMask(field: String, key: String, default: String) {
        val previous = (preferences[key] as? String)?.takeIf { it.isLayoutMask(default.length) }
        values[field] = JsonPrimitive(previous ?: default)
    }

    override fun integer(field: String, key: String, default: Int) {
        values[field] = JsonPrimitive(preferences[key] as? Int ?: default)
    }

    override fun order(field: String, key: String, allowedIds: Set<String>?, repeats: Map<String, Int>) {
        val stored = (preferences[key] as? String).orEmpty()
        val order = runCatching { Json.parseToJsonElement(stored) as JsonArray }.getOrNull()
            .orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
            .filter { allowedIds?.contains(it) ?: dockPreferenceId.matches(it) }
        val counts = mutableMapOf<String, Int>()
        val validOrder = order.filter { id ->
            val count = counts.getOrDefault(id, 0) + 1
            counts[id] = count
            count <= repeats.getOrDefault(id, 1)
        }
        val portableOrder = if (allowedIds == null) validOrder.take(maxDockOrderEntries) else validOrder
        values[field] = JsonArray(portableOrder.map { JsonPrimitive(it.replace('_', '-')) })
    }

    override fun group(field: String, block: ThemeFields.() -> Unit) {
        values[field] = JsonObject(ExportThemeFields(preferences).apply(block).values)
    }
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
            optional("customAccent") { integer("customAccent", customColorKey, androidx.compose.ui.graphics.Color.Green.hashCode()) }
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
            homeLayouts()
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
        ThemeCategory.GLASS -> glass()
    }
}

private fun ImportThemeFields.readCategory(category: ThemeCategory, schemaVersion: Int): ThemeSettings {
    fields(category, schemaVersion)
    val settings = result()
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
    val names = mutableMapOf<String, String>()
    val plainTypes = mutableMapOf<String, String>()
    var category = ThemeCategory.COLORS
    val collector = object : ThemeFields {
        private val groups = mutableListOf<String>()

        private fun record(key: String, field: String, type: String) {
            names[key] = (groups.filterNot { it == "actionButtons" } + field).joinToString(" / ")
            if (category != ThemeCategory.GLASS || key == glassEnabledKey) plainTypes[key] = type
        }
        override fun flag(field: String, key: String, default: Boolean) {
            record(key, field, "boolean")
        }

        override fun number(field: String, key: String, range: ClosedFloatingPointRange<Double>, default: Float, allowDefault: Boolean) {
            record(key, field, "float")
        }

        override fun option(field: String, key: String, default: String, values: Set<String>) {
            record(key, field, "string")
        }

        override fun layoutMask(field: String, key: String, default: String) {
            record(key, field, "string")
        }

        override fun integer(field: String, key: String, default: Int) {
            record(key, field, "int")
        }

        override fun order(field: String, key: String, allowedIds: Set<String>?, repeats: Map<String, Int>) {
            record(key, field, "string")
        }

        override fun group(field: String, block: ThemeFields.() -> Unit) {
            groups.add(field)
            try {
                block()
            } finally {
                groups.removeAt(groups.lastIndex)
            }
        }
    }
    for (schema in 1..ThemeAppearanceV3) {
        ThemeCategory.entries.forEach {
            category = it
            collector.fields(it, schema)
        }
    }
    names to plainTypes
}

internal inline fun <reified T : Enum<T>> ThemeFields.option(
    field: String, key: String, default: T, excluded: Set<T> = emptySet(),
) = option(field, key, default.name, enumValues<T>().filterNot { it in excluded }.map { it.name }.toSet())

private inline fun <reified T : Enum<T>> ThemeFields.option(field: String, preference: Preference.Key<T>) =
    option(field, preference.key, preference.default)

private fun String.isLayoutMask(length: Int): Boolean = this.length == length && all { it == '0' || it == '1' }

internal class ImportThemeFields(content: JsonElement, private val schemaVersion: Int) : ThemeFields {
    private val remaining = (content as? JsonObject ?: error("Expected theme settings object")).toMutableMap()
    private val values = mutableMapOf<String, Any>()

    fun has(field: String): Boolean = field in remaining

    fun requireNonEmptyGroup() {
        require(remaining.isNotEmpty()) { "Expected at least one theme setting" }
    }

    fun result(): Map<String, Any> {
        require(remaining.isEmpty()) { "Unrecognized theme fields" }
        return values
    }

    override fun flag(field: String, key: String, default: Boolean) {
        values[key] = readBoolean(field)
    }

    override fun number(field: String, key: String, range: ClosedFloatingPointRange<Double>, default: Float, allowDefault: Boolean) {
        val primitive = primitive(field)
        if (allowDefault && primitive == JsonNull) {
            values[key] = UseThemeDefault
            return
        }
        require(!primitive.isString && jsonNumber.matches(primitive.content)) { "Invalid number for $field" }
        val value = primitive.content.toDoubleOrNull()
        require(value != null && value in range) { "Number outside range for $field" }
        values[key] = value.toFloat()
    }

    override fun option(field: String, key: String, default: String, values: Set<String>) {
        val value = primitive(field)
        require(value.isString) { "Invalid value for $field" }
        this.values[key] = requireNotNull(values.firstOrNull { wireName(it) == value.content }) { "Unknown value for $field" }
    }

    override fun layoutMask(field: String, key: String, default: String) {
        val value = primitive(field)
        require(value.isString && value.content.isLayoutMask(default.length)) { "Invalid layout mask for $field" }
        values[key] = value.content
    }

    override fun integer(field: String, key: String, default: Int) {
        val value = primitive(field)
        require(!value.isString) { "Invalid integer for $field" }
        values[key] = requireNotNull(runCatching { value.content.toBigDecimalOrNull()?.intValueExact() }.getOrNull())
    }

    override fun order(field: String, key: String, allowedIds: Set<String>?, repeats: Map<String, Int>) {
        val importedOrder = remaining.remove(field) as? JsonArray ?: error("Invalid order for $field")
        val order = if (schemaVersion == 1 && key in setOf(miniPlayerButtonOrderKey, playerActionBarButtonOrderKey)) {
            importedOrder.filterNot { it == JsonPrimitive("video") }
        } else importedOrder
        if (key == playerActionBarTopSlotsKey) {
            require(order.size == defaultPlayerActionBarTopSlots.size) { "Invalid seat count in $field" }
        }
        require(order.size <= (allowedIds?.size ?: maxDockOrderEntries) + repeats.values.sum() - repeats.size) { "Too many buttons in $field" }
        val names = order.map { element ->
            val value = element as? JsonPrimitive ?: error("Invalid button in $field")
            require(value.isString) { "Invalid button in $field" }
            if (allowedIds == null) {
                val id = value.content.replace('-', '_')
                require(dockPreferenceId.matches(id) && '_' !in value.content) { "Invalid dock icon ID" }
                id
            } else {
                requireNotNull(allowedIds.firstOrNull { it.replace('_', '-') == value.content }) { "Unknown button in $field" }
            }
        }
        require(names.groupingBy { it }.eachCount().all { (id, count) -> count <= (repeats[id] ?: 1) }) {
            "Duplicate entries in $field"
        }
        values[key] = JsonArray(names.map(::JsonPrimitive)).toString()
    }

    override fun group(field: String, block: ThemeFields.() -> Unit) {
        values.putAll(ImportThemeFields(requireNotNull(remaining.remove(field)), schemaVersion).apply(block).result())
    }

    fun readBoolean(field: String): Boolean {
        val value = primitive(field)
        require(!value.isString && value.content in setOf("true", "false")) { "Invalid boolean for $field" }
        return value.content == "true"
    }

    private fun primitive(field: String): JsonPrimitive =
        requireNotNull(remaining.remove(field) as? JsonPrimitive) { "Missing or invalid field $field" }
}

// Dock IDs are drawable resource entry names registered across all destinations.
private val dockPreferenceId = Regex("[a-z][a-z0-9_]{0,79}")
private const val maxDockOrderEntries = 512

private val camelBoundary = Regex("([a-z0-9])([A-Z])|([A-Z])([A-Z][a-z])")
private val jsonNumber = Regex("-?(?:0|[1-9][0-9]*)(?:[.][0-9]+)?(?:[eE][+-]?[0-9]+)?")

internal fun wireName(name: String): String =
    camelBoundary.replace(name) { match ->
        val (_, lower, upper, acronym, next) = match.groupValues
        if (lower.isNotEmpty()) "$lower-$upper" else "$acronym-$next"
    }.lowercase(Locale.ROOT)
