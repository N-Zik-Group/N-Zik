package app.n_zik.android.feature.settings.components.common.registry

import android.content.Context
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.core.configuration.contentTranslationChoices
import app.n_zik.android.data.sync.isYouTubeSyncBuild
import app.n_zik.android.feature.settings.components.appearance.preview.creators.ThemeStoreCreatorTarget
import app.n_zik.android.feature.settings.components.appearance.preview.store.THEME_STORE_CREATOR_TAB
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.search.YouTubeSyncMasterTarget
import app.n_zik.android.feature.settings.components.common.search.matchesSearch
import app.n_zik.android.feature.settings.components.common.search.matchesSettingsTerms
import app.n_zik.android.feature.settings.components.common.search.normalizedSettingsText
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.common.updates.hasAutoUpdate
import app.n_zik.android.feature.settings.components.ui.glass.glassDestinationKeywordResources
import app.n_zik.android.feature.settings.components.ui.glass.isGlassSearchLabelSupported
import app.n_zik.android.updater.services.Updater

/** Global row for a category, compatibility tab or dedicated route; descriptions feed search. */
data class SettingsPageItem(
    val labelRes: Int,
    val iconRes: Int,
    val descriptionRes: Int,
    val group: Int,
    val tab: Int? = null,
    val route: String? = null,
    val keywordRes: List<Int> = emptyList(),
    val categoryId: String? = null,
)

/** Group card holding the active profile, About and Update. */
const val SETTINGS_GROUP_ABOUT_UPDATE = 1

/** Group card holding the 8 remaining categories (spec layout, card 2). */
const val SETTINGS_GROUP_CATEGORIES = 2

/** Updater destination, kept next to About on Global. */
val SettingsUpdateItem = SettingsPageItem(
    labelRes = R.string.common_action_update,
    iconRes = R.drawable.update,
    descriptionRes = R.string.settings_global_update_description,
    group = SETTINGS_GROUP_ABOUT_UPDATE,
    route = NavRoutes.updater.name,
    keywordRes = listOf(
        R.string.common_action_update,
        R.string.updates_changelog_title,
        R.string.updates_changelog_search_label,
        R.string.updates_action_check,
        R.string.updates_available,
        R.string.updates_automatic_check_title,
        R.string.updates_beta_enabled_label,
    ),
)

internal const val UPDATER_SETTINGS_TARGET_ARGUMENT = "settingsTarget"
internal const val UPDATER_OPEN_OPTIONS_TARGET = "options"
internal const val UPDATER_CHANGELOG_TARGET = "changelog"

internal enum class UpdaterSettingsOption(val routeKey: String, val labelRes: Int) {
    Translation("translation", R.string.common_translation_title),
    AutomaticCheck("automatic-check", R.string.updates_automatic_check_title),
    DownloadCurrentVersion("download-current-version", R.string.updates_action_download_current_version),
    ClearCache("clear-cache", R.string.recovery_clear_cache),
    BetaUpdates("beta-updates", R.string.updates_beta_enabled_label);

    fun labelWithValue(label: String, value: String): String = when (this) {
        DownloadCurrentVersion -> "$label ($value)"
        else -> "$label: $value"
    }
}

internal fun updaterSettingsOptionForQuery(
    context: Context,
    query: String,
    autoUpdate: Boolean = hasAutoUpdate(),
    versionName: String = BuildConfig.VERSION_NAME,
): UpdaterSettingsOption? {
    val title = normalizedSettingsText(context.getString(SettingsUpdateItem.labelRes))
    val normalizedQuery = normalizedSettingsText(query)
    if (normalizedQuery.isEmpty() || normalizedQuery == title) return null
    val optionQuery = normalizedQuery.removePrefix("$title ").removeSuffix(" $title")
    val options = UpdaterSettingsOption.entries.filter {
        when (it) {
            UpdaterSettingsOption.Translation -> true
            UpdaterSettingsOption.BetaUpdates -> autoUpdate && Updater.supportsBetaUpdatePreference(versionName)
            else -> autoUpdate
        }
    }.associateWith { context.getString(it.labelRes) }
    options.entries.firstOrNull { (option, label) ->
        val values = when (option) {
            UpdaterSettingsOption.Translation -> contentTranslationChoices.map { context.getString(it.textId) }
            UpdaterSettingsOption.AutomaticCheck ->
                listOf(R.string.common_state_on, R.string.updates_check_mode_ask, R.string.common_state_off).map(context::getString)
            UpdaterSettingsOption.BetaUpdates ->
                listOf(R.string.common_state_on, R.string.common_state_off).map(context::getString)
            UpdaterSettingsOption.DownloadCurrentVersion -> listOf(versionName)
            else -> emptyList()
        }
        normalizedSettingsText(label) == optionQuery ||
            values.any { value -> normalizedSettingsText(option.labelWithValue(label, value)) == optionQuery } ||
            (option == UpdaterSettingsOption.Translation && values.any { value ->
                val normalizedLabel = normalizedSettingsText(label)
                val queryValue = optionQuery.removePrefix(normalizedLabel).trimStart(' ', ':')
                queryValue != optionQuery && queryValue.isNotEmpty() &&
                    normalizedSettingsText(value).startsWith(queryValue)
            })
    }?.let { return it.key }
    val automaticCheck = UpdaterSettingsOption.AutomaticCheck
    val automaticLabel = options[automaticCheck]?.let(::normalizedSettingsText)
    if (automaticLabel != null && listOf(R.string.common_state_on, R.string.updates_check_mode_ask, R.string.common_state_off).any { state ->
            val value = normalizedSettingsText(context.getString(state))
            val qualifier = optionQuery.removePrefix("$value ").removeSuffix(" $value")
            optionQuery == value || (qualifier != optionQuery && automaticLabel.contains(qualifier))
        }) return automaticCheck
    return options.entries.singleOrNull { normalizedSettingsText(it.value).contains(optionQuery) }?.key
}

internal fun SettingsPageItem.isUpdaterSettingsItem(): Boolean =
    route?.substringBefore('?') == NavRoutes.updater.name

internal fun SettingsPageItem.hasPrioritySearchMatch(context: Context, normalizedQuery: String): Boolean =
    normalizedSettingsText(context.getString(labelRes)) == normalizedQuery &&
        !(isUpdaterSettingsItem() && labelRes == UpdaterSettingsOption.ClearCache.labelRes)

/** Dedicated Glass destination in the same Global group as Theme and Interface. */
val SettingsGlassItem = SettingsPageItem(
    labelRes = R.string.glass_effect_title,
    iconRes = R.drawable.droplet,
    descriptionRes = R.string.glass_effect_summary,
    group = 3,
    route = SETTINGS_GLASS_ROUTE,
    keywordRes = listOf(
        R.string.glass_effect_title, R.string.glass_effect_summary, R.string.glass_effect_enabled_title,
        R.string.glass_effect_tint_source, R.string.glass_effect_material,
        R.string.glass_effect_custom_color, R.string.glass_effect_frost_strength,
        R.string.glass_effect_group_material, R.string.glass_effect_group_color, R.string.glass_effect_group_edges,
        R.string.glass_effect_group_readability, R.string.glass_effect_dialog_dimming, R.string.glass_effect_menu_dimming,
        R.string.glass_effect_group_where, R.string.glass_effect_quality_fastest, R.string.glass_effect_quality_balanced,
        R.string.glass_effect_quality_high, R.string.glass_effect_color_vibrancy, R.string.glass_effect_frost, R.string.glass_effect_tint,
        R.string.glass_effect_tint_strength, R.string.glass_effect_film, R.string.glass_effect_active_tab_indicator,
        R.string.glass_effect_rim, R.string.glass_effect_refraction_depth, R.string.glass_effect_refraction_amount,
        R.string.glass_effect_dispersion, R.string.glass_effect_depth_enabled, R.string.glass_effect_where_bottom_bar,
        R.string.glass_effect_where_mini_player, R.string.glass_effect_where_header, R.string.glass_effect_where_menus,
    ) + glassDestinationKeywordResources(),
)

val SettingsThemeStoreItem = SettingsPageItem(
    R.string.theme_store_title,
    R.drawable.color_palette,
    R.string.theme_store_preview_description,
    group = 3,
    route = SETTINGS_THEME_STORE_ROUTE,
)

internal val SettingsThemeStoreCreatorItem = SettingsPageItem(
    labelRes = R.string.theme_store_creator,
    iconRes = R.drawable.person,
    descriptionRes = R.string.theme_store_publish_description,
    group = SettingsThemeStoreItem.group,
    route = "${NavRoutes.themeStore.name}?tab=$THEME_STORE_CREATOR_TAB",
    keywordRes = listOf(
        R.string.theme_store_creator_profile,
        R.string.theme_store_edit_creator,
        R.string.theme_store_creator_identity,
        R.string.theme_store_creator_publish,
        R.string.theme_store_creator_publish_theme,
        R.string.theme_store_creator_edit_theme,
        R.string.theme_store_creator_submissions,
        R.string.theme_store_group_publishing_access,
        R.string.theme_store_group_theme_publication,
        R.string.theme_store_group_review_status,
        R.string.theme_store_group_local_editing,
        R.string.theme_store_creator_my_themes,
        R.string.theme_store_local_themes,
        R.string.theme_store_create_local,
        R.string.theme_store_edit_local,
    ),
)

val SettingsCategories: List<SettingsPageItem> = listOf(
    SettingsPageItem(R.string.settings_general_title, R.drawable.ic_launcher_monochrome, R.string.settings_general_page_description, SETTINGS_GROUP_CATEGORIES, tab = 0),
    SettingsPageItem(R.string.settings_interface_page_title, R.drawable.ui, R.string.settings_interface_page_description, SETTINGS_GROUP_CATEGORIES, tab = 1),
    SettingsPageItem(R.string.player_appearance, R.drawable.color_palette, R.string.settings_player_appearance_page_description, SETTINGS_GROUP_CATEGORIES, tab = 2),
    SettingsPageItem(R.string.settings_recommendations_title, R.drawable.sparkles, R.string.home_feed_description, SETTINGS_GROUP_CATEGORIES, tab = 3),
    SettingsPageItem(R.string.settings_data_title, R.drawable.server, R.string.settings_data_page_description, SETTINGS_GROUP_CATEGORIES, tab = 4),
    SettingsPageItem(R.string.settings_accounts_title, R.drawable.person, R.string.settings_accounts_page_description, SETTINGS_GROUP_CATEGORIES, tab = 5),
    SettingsPageItem(R.string.settings_network_title, R.drawable.network, R.string.network_settings_description, SETTINGS_GROUP_CATEGORIES, tab = 6),
    SettingsPageItem(R.string.settings_miscellaneous_title, R.drawable.equalizer, R.string.settings_miscellaneous_page_description, SETTINGS_GROUP_CATEGORIES, tab = 7),
    SettingsPageItem(R.string.about_title, R.drawable.information, R.string.settings_about_page_description, SETTINGS_GROUP_ABOUT_UPDATE, tab = 8),
)

/** Titleless Global card; grouping remains registry data. */
data class SettingsPageGroup(
    val group: Int,
)

val SettingsPageGroups: List<SettingsPageGroup> = (1..7).map(::SettingsPageGroup)

/** Global order starts with Profiles, About and Update. Glass follows the Interface destinations. */
val SettingsPageItems: List<SettingsPageItem> = OrganizedSettingsCategories.map { category ->
    SettingsPageItem(category.labelRes, category.iconRes, category.descriptionRes, category.group, categoryId = category.id)
}.flatMap { item ->
    when (item.categoryId) {
        "about" -> listOf(item, SettingsUpdateItem)
        "interface" -> listOf(item, SettingsThemeStoreItem, SettingsGlassItem)
        else -> listOf(item)
    }
}

internal fun SettingsPageItem.isThemeStoreCreatorPage(): Boolean =
    route?.startsWith("${NavRoutes.themeStore.name}?tab=$THEME_STORE_CREATOR_TAB") == true

private val settingsSearchDestinations = SettingsPageItems.filter { it.route != null } + SettingsThemeStoreCreatorItem

private val youtubeSyncDetailCards = setOf(
    R.string.sync_imported_playlists_automatic_title,
    R.string.sync_import_from_youtube,
    R.string.sync_push_to_youtube,
)

internal fun SettingsEntryTarget.requiresYouTubeSyncBuild(): Boolean =
    cardTitleRes in youtubeSyncDetailCards ||
        (cardTitleRes == R.string.sync_data_with_ytm_account && id != YouTubeSyncMasterTarget)

internal fun SettingsCardRegistryEntry.requiresYouTubeSyncBuild(): Boolean = titleRes in youtubeSyncDetailCards

internal val YouTubeSyncMasterKeywords = listOf(
    R.string.settings_youtube_library_sync_content_description,
    R.string.account_youtube_sync_build_required,
    R.string.account_youtube_sync_browse_required,
)

/** Blank Global queries defer to the category list. */
fun searchSettingsCards(context: Context, query: String): List<SettingsCardRegistryEntry> =
    searchSettingsCards(context, query, isYouTubeSyncBuild())

internal fun searchSettingsCards(
    context: Context,
    query: String,
    youtubeSyncSupported: Boolean,
): List<SettingsCardRegistryEntry> {
    val needle = normalizedSettingsText(query)
    if (needle.isEmpty()) return emptyList()
    val entryMatches = searchSettingsEntries(context, query, youtubeSyncSupported).map { it.tab to it.cardTitleRes }.toSet()
    return OrganizedSettingsCards.filter { card ->
        card.tab to card.titleRes in entryMatches || card.matchesSearch(context, needle, youtubeSyncSupported)
    }
}

/** A blank in-page query includes every card in the tab. */
fun visibleCardTitleRes(context: Context, tab: Int, query: String): Set<Int> {
    val cards = SettingsCards.filter { it.tab == tab }
    if (query.isBlank()) return cards.mapTo(HashSet(cards.size)) { it.titleRes }
    return searchSettingsCards(context, query).filter { it.tab == tab }.mapTo(HashSet()) { it.titleRes }
}

/** Searches dedicated Global destinations; categories have their own search results. */
fun searchSettingsPageItems(context: Context, query: String): List<SettingsPageItem> {
    val needle = normalizedSettingsText(query)
    if (needle.isEmpty()) return emptyList()
    val queryTerms = needle.split(' ').sortedByDescending(String::length)
    val storeTitle = normalizedSettingsText(context.getString(SettingsThemeStoreItem.labelRes))
    return settingsSearchDestinations.mapNotNull { item ->
        if (item == SettingsUpdateItem) item.updateMatch(context, needle)?.let { return@mapNotNull it }
        if (item == SettingsThemeStoreCreatorItem) {
            if (needle == storeTitle) return@mapNotNull null
            item.creatorMatch(context, needle, storeTitle, queryTerms)?.let { return@mapNotNull it }
        }
        item.takeIf { it.matchesResources(context, needle, queryTerms) }
    }
}

private fun SettingsPageItem.updateMatch(context: Context, needle: String): SettingsPageItem? {
    val updateTitle = normalizedSettingsText(context.getString(labelRes))
    if (needle == updateTitle) return this
    val updaterQuery = needle.removePrefix("$updateTitle ").removeSuffix(" $updateTitle")
    val changelogLabel = normalizedSettingsText(context.getString(R.string.updates_changelog_search_label))
    val releaseNotesHeading = normalizedSettingsText(context.getString(R.string.updates_changelog_title, ""))
    if (updaterQuery.isNotEmpty() &&
        (changelogLabel.contains(updaterQuery) || releaseNotesHeading.contains(updaterQuery))
    ) {
        return copy(
            labelRes = R.string.updates_changelog_search_label,
            route = "${route}?$UPDATER_SETTINGS_TARGET_ARGUMENT=$UPDATER_CHANGELOG_TARGET",
        )
    }
    val option = updaterSettingsOptionForQuery(context, needle)
    if (option != null) {
        return copy(
            labelRes = option.labelRes,
            route = "${route}?$UPDATER_SETTINGS_TARGET_ARGUMENT=${option.routeKey}",
        )
    }
    return null
}

private fun SettingsPageItem.creatorMatch(
    context: Context,
    needle: String,
    storeTitle: String,
    queryTerms: List<String>,
): SettingsPageItem? {
    val creatorTitle = normalizedSettingsText(context.getString(labelRes))
    if (needle == creatorTitle) return this
    val creatorQuery = needle.removePrefix("$storeTitle ").removeSuffix(" $storeTitle")
    if (creatorQuery == creatorTitle) return this
    val specific = creatorTarget(context, creatorQuery)
    if (specific != null) {
        val (target, label) = specific
        return copy(labelRes = label, route = "${route}&target=${target.routeKey}")
    }
    if (queryTerms.size > 1 && ("$storeTitle $creatorTitle".contains(needle) || "$creatorTitle $storeTitle".contains(needle))) {
        return this
    }
    return null
}

private fun creatorTarget(
    context: Context,
    creatorQuery: String,
): Pair<ThemeStoreCreatorTarget, Int>? {
    val exact = ThemeStoreCreatorTarget.entries.firstNotNullOfOrNull { target ->
        target.labels.firstOrNull { normalizedSettingsText(context.getString(it)) == creatorQuery }
            ?.let { target to it }
    }
    return exact ?: ThemeStoreCreatorTarget.entries.filter { target ->
        target.labels.any { normalizedSettingsText(context.getString(it)).contains(creatorQuery) }
    }.singleOrNull()?.let { target -> target to target.labels.first() }
}

private fun SettingsPageItem.matchesResources(
    context: Context,
    needle: String,
    queryTerms: List<String>,
): Boolean = (listOf(labelRes, descriptionRes) + keywordRes).any { resource ->
    if (!supportsSearchResource(resource)) return@any false
    val text = normalizedSettingsText(context.getString(resource))
    val matches = text.contains(needle) ||
        matchesSettingsTerms(text.split(' ').toSet(), queryTerms) ||
        (this == SettingsThemeStoreCreatorItem && queryTerms.size > 1 && queryTerms.all(text::contains))
    matches && (this != SettingsGlassItem || isGlassSearchLabelSupported(context, resource))
}

private fun SettingsPageItem.supportsSearchResource(resource: Int): Boolean {
    if (this == SettingsUpdateItem && !hasAutoUpdate() &&
        resource != labelRes && resource != R.string.updates_changelog_title &&
        resource != R.string.updates_changelog_search_label
    ) return false
    if (resource != R.string.updates_beta_enabled_label) return true
    return hasAutoUpdate() && Updater.supportsBetaUpdatePreference(BuildConfig.VERSION_NAME)
}
