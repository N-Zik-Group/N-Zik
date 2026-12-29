package app.n_zik.android.feature.settings.components.common.search

import java.lang.ref.WeakReference
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.core.configuration.isAtLeastAndroid12
import app.n_zik.android.core.configuration.isAtLeastAndroid13
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.ondevice.hasDeviceAudioPermission
import app.n_zik.android.data.profiles.cleanup.CleanupAction
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.sync.isYouTubeSyncBuild
import app.n_zik.android.feature.bridge.screen.BridgeSettingsSection
import app.n_zik.android.feature.bridge.screen.BridgeSettingsTargetArgument
import app.n_zik.android.feature.home.screen.defaultHomePageChoices
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.search.components.history.filterSearchHistory
import app.n_zik.android.feature.search.components.history.normalizeSearchText
import app.n_zik.android.feature.settings.components.accounts.discord.DiscordButtonField
import app.n_zik.android.feature.settings.components.accounts.lastfm.isLastFmSettingsAvailable
import app.n_zik.android.feature.settings.components.appearance.cards.PlayerSongSwipeSetting
import app.n_zik.android.feature.settings.components.common.categories.settingsCardTargetId
import app.n_zik.android.feature.settings.components.common.index.AboutAuthorSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.AboutSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.index.EmbeddedSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.index.PrivacySettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryDescriptions
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.index.SettingsNestedEntryTargets
import app.n_zik.android.feature.settings.components.common.index.aboutAuthorSearchLabel
import app.n_zik.android.feature.settings.components.common.index.isProfileShortcutSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.profileShortcutSettingsTargets
import app.n_zik.android.feature.settings.components.common.index.settingsEntryChoiceLabels
import app.n_zik.android.feature.settings.components.common.registry.OrganizedSettingsCards
import app.n_zik.android.feature.settings.components.common.registry.OrganizedSettingsCategories
import app.n_zik.android.feature.settings.components.common.registry.SETTINGS_GLASS_ROUTE
import app.n_zik.android.feature.settings.components.common.registry.SettingsCardRegistryEntry
import app.n_zik.android.feature.settings.components.common.registry.SettingsCards
import app.n_zik.android.feature.settings.components.common.registry.cardsForCategory
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.registry.displayTitle
import app.n_zik.android.feature.settings.components.common.registry.requiresYouTubeSyncBuild
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetAllTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetChooserTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetDownloadsTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetGlassTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetListenTogetherTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetPlaybackTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetPrivacyTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetRewindTarget
import app.n_zik.android.feature.settings.components.data.cleanup.searchTargetId
import app.n_zik.android.feature.settings.components.data.cleanup.storageCleanupSearchLabels
import app.n_zik.android.feature.settings.components.ui.glass.GlassSearchOptions
import app.n_zik.android.feature.settings.components.ui.glass.GlassSearchParent
import app.n_zik.android.feature.settings.components.ui.glass.GlassSectionGroupTitles
import app.n_zik.android.feature.settings.components.ui.glass.glassSearchOption
import app.n_zik.android.feature.settings.components.ui.glass.isGlassSearchLabelSupported
import app.n_zik.android.integration.pip.supportsPictureInPicture
import app.n_zik.android.updater.models.UpdateEndpoints

val AllSettingsEntryTargets: List<SettingsEntryTarget> by lazy {
    val entriesByCard = (SettingsEntryTargets + EmbeddedSettingsEntryTargets + AboutSettingsEntryTargets +
        PrivacySettingsEntryTargets).groupBy { it.tab to it.cardTitleRes }
    val nestedByOpener = SettingsNestedEntryTargets.groupBy { it.nestedDestination?.openerId }
    val lastInterfaceCard = cardsForCategory("interface").last()
    buildList {
        OrganizedSettingsCards.forEach { card ->
            entriesByCard[card.tab to card.titleRes].orEmpty().forEach { entry ->
                add(entry)
                addAll(nestedByOpener[entry.id].orEmpty())
            }
            if (card == lastInterfaceCard) {
                addAll(GlassSearchOptions.map { it.target })
            }
        }
    }
}

private val settingsSearchSeparators = Regex("[&/／＆›]+")
private val settingsCountedLabelNumber = Regex("(?<!\\p{Nd})\\p{Nd}{1,4}(?!\\p{Nd})")
internal val portraitOnlySettingsSearchLabels = setOf(
    R.string.settings_lyrics_top_spacing_label,
    R.string.player_top_spacing_description,
    R.string.player_artwork_hidden_swipe_animation,
    R.string.settings_transition_slide_vertical,
    R.string.settings_transition_fade,
    R.string.settings_transition_scale,
    R.string.player_artwork_transition_circular,
    R.string.settings_player_artwork_carousel_label,
    R.string.settings_player_expanded_artwork_size_label,
)

internal fun normalizedSettingsText(text: String): String =
    normalizeSearchText(text.replace(settingsSearchSeparators, " "))

/** Matches reversed terms and word prefixes without combining terms from unrelated labels. */
internal fun matchesSettingsTerms(words: Set<String>, queryTerms: List<String>): Boolean {
    if (queryTerms.size < 2 || words.size < queryTerms.size) return false
    val remaining = words.toMutableSet()
    return queryTerms.all { term ->
        val word = if (term in remaining) term else
            remaining.firstOrNull { term.length >= 2 && it.startsWith(term) }
        word != null && remaining.remove(word)
    }
}

internal fun filterSettingsSearchHistory(queries: List<String>, input: String): List<String> =
    filterSearchHistory(queries, input, ::normalizedSettingsText)

/** Searches a configuration-specific index without resolving resources on each keystroke. */
fun searchSettingsEntries(context: Context, query: String): List<SettingsEntryTarget> =
    searchSettingsEntries(context, query, isYouTubeSyncBuild())

internal fun searchSettingsEntries(
    context: Context,
    query: String,
    profileShortcutIndex: SettingsEntrySearchIndex?,
    hasAudioPermission: Boolean? = null,
    countedLabels: Map<Int, String> = emptyMap(),
): List<SettingsEntryTarget> =
    searchSettingsEntries(
        context, query, isYouTubeSyncBuild(),
        profileShortcutIndex = profileShortcutIndex,
        hasAudioPermission = hasAudioPermission,
        countedLabels = countedLabels,
    )

@Composable
internal fun rememberSettingsAudioPermission(context: Context): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var granted by remember(context) { mutableStateOf(context.hasDeviceAudioPermission()) }
    DisposableEffect(context, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = context.hasDeviceAudioPermission()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return granted
}

internal fun searchSettingsEntries(
    context: Context,
    query: String,
    youtubeSyncSupported: Boolean,
    lastFmSupported: Boolean = isLastFmSettingsAvailable(),
    profileShortcutIndex: SettingsEntrySearchIndex? = null,
    hasAudioPermission: Boolean? = null,
    countedLabels: Map<Int, String> = emptyMap(),
): List<SettingsEntryTarget> {
    if (query.isBlank()) return emptyList()
    val resources = context.resources
    val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val activeSwipeSetting = PlayerSongSwipeSetting.forLayout(
        context.preferences.getEnum(playerTypeKey, PlayerType.Essential),
        isLandscape,
    )
    val homePageLabels = defaultHomePageChoices(context).map { resources.getString(it.textId) }
    val currentChoiceLabels = mapOf("ui.user_interface.default_page" to homePageLabels)
    return settingsEntrySearchIndex(resources).search(query, profileShortcutIndex, currentChoiceLabels, countedLabels).filter { result ->
        when {
            !youtubeSyncSupported && result.requiresYouTubeSyncBuild() -> false
            !lastFmSupported && result.cardTitleRes == R.string.settings_lastfm_title -> false
            isLandscape && result.labelRes in portraitOnlySettingsSearchLabels -> false
            result.id.startsWith("general.picture_in_picture.") &&
                result.id != "general.picture_in_picture.settings_enable_pip" -> supportsPictureInPicture(context)
            result.cardTitleRes == R.string.glass_effect_title -> isGlassSearchLabelSupported(context, result.labelRes)
            result.id == LocalMusicPermissionTarget -> !(hasAudioPermission ?: context.hasDeviceAudioPermission())
            PlayerSongSwipeSetting.entries.any { it.target == result.id } -> result.id == activeSwipeSetting.target
            else -> true
        }
    }.map { result ->
        val countedLabel = result.countedLabelRes?.let(countedLabels::get)
        if (countedLabel == null) result else result.copy(displayLabel = countedLabel)
    }
}

internal class SettingsEntrySearchIndex(
    entries: List<SettingsEntryTarget>,
    descriptions: Map<String, Int>,
    choiceLabels: ((Int) -> String) -> Map<String, List<String>> = { emptyMap() },
    scopeTitles: (SettingsEntryTarget) -> List<Int> = { listOfNotNull(it.searchScopeTitleRes()) },
    resolveString: (Int) -> String,
) {
    private data class IndexedEntry(
        val target: SettingsEntryTarget,
        val labels: List<String>,
        val labelTerms: List<Set<String>>,
        val keywords: List<String>,
        val choices: List<String>,
        val scopes: List<String>,
        val scopeTerms: List<Set<String>>,
        val qualifiedLabels: List<String>,
        val qualifiedTerms: List<Set<String>>,
    )

    private val entries: List<IndexedEntry>

    init {
        val strings = mutableMapOf<Int, String>()
        fun resource(id: Int) = strings.getOrPut(id) { resolveString(id) }
        val normalizedStrings = mutableMapOf<Int, String>()
        fun normalizedResource(id: Int) = normalizedStrings.getOrPut(id) { normalizedSettingsText(resource(id)) }
        val choices = choiceLabels(::resource)
        this.entries = entries.map { entry ->
            val buttonField = DiscordButtonField.forTarget(entry.id)
            val labels = if (entry.id == AboutAuthorSettingsTarget) listOf(
                normalizedSettingsText(aboutAuthorSearchLabel(::resource)),
                normalizedSettingsText(UpdateEndpoints.REAL_OWNER),
            ).distinct() else listOfNotNull(
                if (entry.displayLabel != null || entry.labelFormatRes != null) {
                    normalizedSettingsText(entry.searchLabel(::resource))
                } else normalizedResource(entry.labelRes),
                buttonField?.let { normalizedSettingsText(it.title(::resource)) },
                buttonField?.let { normalizedSettingsText(it.title(::resource, separator = " ")) },
            ).distinct()
            // Home is also a selectable default page. Only the live choices may match it here.
            val scopes = scopeTitles(entry).filterNot {
                entry.id == "ui.user_interface.default_page" && it == R.string.home_title
            }.map(::normalizedResource).filter { it.isNotEmpty() && it !in labels }.distinct()
            val indexedChoices = if (entry.id.startsWith("glass.")) {
                glassSearchOption(entry.id)?.choiceRes.orEmpty().map(::normalizedResource)
            } else {
                choices[entry.id].orEmpty().map(::normalizedSettingsText)
            }
            IndexedEntry(
                entry,
                labels,
                labels.map { it.split(' ').toSet() },
                buildList {
                    (entry.keywordRes + listOfNotNull(descriptions[entry.id]) + storageCleanupSearchLabels(entry.id))
                        .mapTo(this, ::normalizedResource)
                    // Some translations spell out the feature instead of keeping its acronym.
                    if (entry.id == "general.picture_in_picture.open") add("pip")
                },
                indexedChoices.distinct(),
                scopes,
                scopes.map { it.split(' ').toSet() },
                scopes.flatMap { scope -> labels.flatMap { listOf("$scope $it", "$it $scope") } },
                scopes.flatMap { scope -> labels.map { "$scope $it".split(' ').toSet() } },
            )
        }
    }

    fun search(query: String): List<SettingsEntryTarget> = search(query, additionalIndex = null)

    fun search(
        query: String,
        additionalIndex: SettingsEntrySearchIndex?,
        currentChoiceLabels: Map<String, List<String>> = emptyMap(),
        countedLabels: Map<Int, String> = emptyMap(),
    ): List<SettingsEntryTarget> {
        val needle = normalizedSettingsText(query)
        if (needle.isEmpty()) return emptyList()
        val tokens = needle.split(' ').sortedByDescending(String::length)
        val hasCount = settingsCountedLabelNumber.find(needle)?.value?.let { it != needle } == true
        // Keep the original four ranks; available choices are a lower-priority fallback.
        val matches = Array(5) { mutableListOf<SettingsEntryTarget>() }
        (entries.asSequence() + additionalIndex?.entries.orEmpty().asSequence()).forEach { entry ->
            val score = entry.rank(needle, tokens, hasCount, countedLabels, currentChoiceLabels) ?: return@forEach
            matches[score].add(entry.target)
        }
        return matches.flatMap { it }.distinctBy { it.id }
    }

    private fun IndexedEntry.rank(
        needle: String,
        tokens: List<String>,
        hasCount: Boolean,
        countedLabels: Map<Int, String>,
        currentChoiceLabels: Map<String, List<String>>,
    ): Int? {
        val countedLabel = if (hasCount) {
            target.countedLabelRes?.let(countedLabels::get)?.let(::normalizedSettingsText)
        } else null
        return when {
            needle in labels || countedLabel == needle -> 0
            labels.any { it.startsWith(needle) } || countedLabel?.startsWith(needle) == true -> 1
            labels.any { it.contains(needle) } || labelTerms.any { matchesSettingsTerms(it, tokens) } -> 2
            matchesQualifiedLabel(needle, tokens) || matchesKeyword(needle) -> 3
            matchesChoice(needle, tokens, currentChoiceLabels[target.id]) -> 4
            else -> null
        }
    }

    private fun IndexedEntry.matchesQualifiedLabel(needle: String, tokens: List<String>): Boolean =
        tokens.size > 1 && scopes.none { it.contains(needle) } &&
            scopeTerms.none { matchesSettingsTerms(it, tokens) } &&
            (qualifiedLabels.any { it.contains(needle) } || qualifiedTerms.any { matchesSettingsTerms(it, tokens) })

    private fun IndexedEntry.matchesKeyword(needle: String): Boolean =
        keywords.any { keyword -> keyword.contains(needle) || labels.any { "$it $keyword" == needle } }

    private fun IndexedEntry.matchesChoice(
        needle: String,
        tokens: List<String>,
        currentLabels: List<String>?,
    ): Boolean {
        val available = currentLabels?.map(::normalizedSettingsText) ?: choices
        return available.any { choice ->
            choiceMatchesTerm(choice, needle) ||
                labels.any { label -> tokens.all { label.contains(it) || choiceMatchesTerm(choice, it) } } ||
                (target.cardTitleRes == R.string.glass_effect_title && matchesGlassChoice(choice, tokens))
        }
    }

    private fun IndexedEntry.choiceMatchesTerm(choice: String, term: String): Boolean =
        if (target.labelRes == R.string.backup_auto_custom_interval_value) choice == term
        else choice.contains(term)

    private fun IndexedEntry.matchesGlassChoice(choice: String, tokens: List<String>): Boolean =
        scopeTerms.any { scope ->
            tokens.any { it in scope && !choice.contains(it) } &&
                tokens.any { it !in scope && choice.contains(it) } &&
                tokens.all { it in scope || choice.contains(it) }
        }
}

private var cachedResources: WeakReference<Resources>? = null
private var cachedConfiguration: Configuration? = null
private var cachedIndex: SettingsEntrySearchIndex? = null

@Synchronized
internal fun settingsEntrySearchIndex(resources: Resources): SettingsEntrySearchIndex {
    val previous = cachedIndex
    if (previous != null && cachedResources?.get() === resources && cachedConfiguration == resources.configuration) {
        return previous
    }
    return SettingsEntrySearchIndex(
        AllSettingsEntryTargets.filter {
            when (it.id) {
                "general.app_behavior.close_app_with_back_button" -> isAtLeastAndroid13
                "general.picture_in_picture.settings_enable_pip_auto" -> isAtLeastAndroid12
                else -> true
            }
        },
        SettingsEntryDescriptions,
        choiceLabels = { resolve ->
            settingsEntryChoiceLabels(resolve, resources.configuration.locales[0]) { id, count ->
                resources.getQuantityString(id, count, count)
            }
        },
        scopeTitles = SettingsEntryTarget::qualifiedSearchTitleResources,
        resolveString = resources::getString,
    ).also {
        cachedResources = WeakReference(resources)
        // Resources mutates its Configuration in place when the app language changes.
        cachedConfiguration = Configuration(resources.configuration)
        cachedIndex = it
    }
}

/** Resolves the card containing an exact search target. */
fun SettingsEntryTarget.parentCard(searchCategoryId: String? = null): SettingsCardRegistryEntry = when {
    id.startsWith("glass.") -> GlassSearchParent
    id == SettingsResetDownloadsTarget && searchCategoryId == "system" ->
        SettingsCards.first { it.tab == tab && it.titleRes == R.string.settings_reset }
    else -> SettingsCards.first { it.tab == tab && it.titleRes == cardTitleRes }
}

internal fun SettingsEntryTarget.destinationCategory(searchCategoryId: String?): String =
    if (id == SettingsResetRewindTarget && searchCategoryId == "rewind") "rewind"
    else parentCard(searchCategoryId).categoryId()

/** Localized location shown before navigation, using the same parent and subgroup as routing. */
fun SettingsEntryTarget.locationDescription(context: Context, searchCategoryId: String? = null): String {
    val card = parentCard(searchCategoryId)
    val category = OrganizedSettingsCategories.first { it.id == destinationCategory(searchCategoryId) }
    val glassSection = glassSearchOption(id)?.sectionTitle
    val nested = nestedDestination
    val opener = nested?.let { destination -> AllSettingsEntryTargets.firstOrNull { it.id == destination.openerId } }
    if (id in setOf(SettingsResetDownloadsTarget, SettingsResetAllTarget, SettingsResetChooserTarget,
            SettingsResetGlassTarget, SettingsResetListenTogetherTarget, SettingsResetPlaybackTarget, SettingsResetPrivacyTarget,
            SettingsResetRewindTarget)
    ) {
        return listOf(R.string.settings_title, category.labelRes, R.string.settings_reset)
            .joinToString(" › ", transform = context::getString)
    }
    return listOfNotNull(context.getString(R.string.settings_title), context.getString(category.labelRes).takeUnless { id.startsWith("glass.") }, card.displayTitle(context),
        card.groupTitleRes?.let(context::getString),
        glassSection?.let(GlassSectionGroupTitles::get)?.let(context::getString),
        glassSection?.let(context::getString),
        innerCardTitleRes?.let(context::getString),
        groupTitleRes?.let(context::getString),
        paletteTitleRes?.let(context::getString),
        opener?.let { context.getString(it.labelRes) },
        nested?.sectionTitleRes?.let(context::getString))
        .distinct().joinToString(" › ")
}

/** Uses the same destination for global and category results, including dedicated settings pages. */
internal fun SettingsEntryTarget.destinationRoute(
    context: Context,
    searchCategoryId: String? = null,
    selectedStorageProfile: ProfileStorageIdentity? = null,
): String {
    if (id.startsWith("glass.")) return "$SETTINGS_GLASS_ROUTE?target=${Uri.encode(id)}"
    if (BridgeSettingsSection.forTarget(id) != null) {
        return "${NavRoutes.bridgeServer.name}?$BridgeSettingsTargetArgument=${Uri.encode(id)}"
    }
    val card = parentCard(searchCategoryId)
    val parent = Uri.encode(settingsCardTargetId(context, card.tab, card.titleRes))
    val target = if (
        searchCategoryId == "data" && card.titleRes == R.string.storage_breakdown_title &&
        selectedStorageProfile != null && id != CleanupAction.THEMES.searchTargetId
    ) {
        "$id|${selectedStorageProfile.generation}|${selectedStorageProfile.id}"
    } else id
    return "settingsCategory/${destinationCategory(searchCategoryId)}?target=${Uri.encode(target)}&parent=$parent"
}

/** Qualifies labels shared by multiple search targets. */
fun SettingsEntryTarget.searchResultTitle(context: Context): String {
    if (labelRes == R.string.settings_reset) return parentCard().displayTitle(context)
    if (id == AboutAuthorSettingsTarget) return aboutAuthorSearchLabel(context::getString)
    val label = DiscordButtonField.forTarget(id)?.title(context::getString) ?: searchLabel(context::getString)
    return searchScopeTitleRes()?.let { "${context.getString(it)} › $label" } ?: label
}

private fun SettingsEntryTarget.searchLabel(resolveString: (Int) -> String): String {
    val label = displayLabel ?: resolveString(labelRes)
    val format = labelFormatRes?.let(resolveString) ?: return label
    return secondLabelRes?.let { format.format(label, resolveString(it)) } ?: format.format(label)
}

private fun SettingsEntryTarget.searchScopeTitleRes(): Int? =
    when {
        id.startsWith("glass.") -> R.string.glass_effect_title
        id in setOf(SettingsResetListenTogetherTarget, SettingsResetPlaybackTarget, SettingsResetPrivacyTarget, SettingsResetRewindTarget) -> R.string.settings_reset
        labelRes == R.string.github_app_installation -> R.string.common_brand_github
        else -> paletteTitleRes ?: nestedDestination?.sectionTitleRes
    }

private fun SettingsEntryTarget.qualifiedSearchTitleResources(): List<Int> {
    val card = parentCard()
    val opener = nestedDestination?.openerId?.let { id -> settingsEntriesById[id] }
    val glassSectionTitle = glassSearchOption(id)?.sectionTitle
    return listOfNotNull(
        searchScopeTitleRes(),
        card.titleRes,
        card.groupTitleRes,
        innerCardTitleRes,
        groupTitleRes,
        glassSectionTitle,
        glassSectionTitle?.let(GlassSectionGroupTitles::get),
        opener?.labelRes,
        nestedDestination?.sectionTitleRes,
    ).distinct()
}

private val settingsEntriesById by lazy { AllSettingsEntryTargets.associateBy { it.id } }

@Composable
internal fun rememberProfileShortcutSettingsIndex(context: Context): SettingsEntrySearchIndex? {
    val configuration = LocalConfiguration.current
    return produceState<SettingsEntrySearchIndex?>(null, context, configuration) {
        value = withContext(NzikDispatchers.DATA) {
            SettingsEntrySearchIndex(
                entries = profileShortcutSettingsTargets(context),
                descriptions = emptyMap(),
                scopeTitles = SettingsEntryTarget::qualifiedSearchTitleResources,
                resolveString = context::getString,
            )
        }
    }.value
}

internal suspend fun findSettingsEntryTarget(context: Context, id: String): SettingsEntryTarget? =
    settingsEntriesById[id] ?: if (isProfileShortcutSettingsTarget(id)) {
        withContext(NzikDispatchers.DATA) {
            profileShortcutSettingsTargets(context).firstOrNull { it.id == id }
        }
    } else null
