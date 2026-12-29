package app.n_zik.android.feature.settings.components.common.search

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import app.n_zik.android.R
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.expandedplayerKey
import app.n_zik.android.data.settings.expandedplayertoggleKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showTipsKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.feature.player.components.actions.readPlayerActionBarTopSlots
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.settings.components.appearance.cards.appearanceBehaviorSearchFallback
import app.n_zik.android.feature.settings.components.common.categories.settingsCardTargetId
import app.n_zik.android.feature.settings.components.common.index.ArtistRoundnessSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.InterfaceRoundnessSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.RewindMasterSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.RewindNotificationSectionTarget
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.index.SettingsNestedEntryTargets
import app.n_zik.android.feature.settings.components.common.index.ThumbnailRoundnessSettingsTarget
import app.n_zik.android.feature.settings.components.common.index.availableForStorageProfile
import app.n_zik.android.feature.settings.components.common.registry.SettingsCardRegistryEntry
import app.n_zik.android.feature.settings.components.common.registry.SettingsGlassItem
import app.n_zik.android.feature.settings.components.common.registry.SettingsPageItem
import app.n_zik.android.feature.settings.components.common.registry.SettingsThemeStoreItem
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.registry.isThemeStoreCreatorPage
import app.n_zik.android.feature.settings.components.common.registry.searchSettingsPageItems
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetAllTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetChooserTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetDownloadsTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetGlassTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetListenTogetherTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetPlaybackTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetPrivacyTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetRewindTarget
import app.n_zik.android.feature.settings.components.common.reset.resetScopeForTarget

private const val STORAGE_CLEANUP_SEARCH_TIMEOUT_MS = 5_000L

internal fun settingsCategorySearchRedirect(categoryId: String, target: String): ((Context) -> String)? {
    if (categoryId == "privacy" && target in setOf(RewindMasterSettingsTarget, "card.9.rw_settings_master")) {
        val rewindMaster = AllSettingsEntryTargets.first { it.id == RewindMasterSettingsTarget }
        return { context -> rewindMaster.destinationRoute(context) }
    }
    val rawTarget = target.substringBefore('|')
    if (categoryId == "player" && rawTarget in setOf(
            InterfaceRoundnessSettingsTarget,
            ThumbnailRoundnessSettingsTarget,
            ArtistRoundnessSettingsTarget,
        )
    ) {
        val movedEntry = AllSettingsEntryTargets.first { it.id == rawTarget }
        return { context -> movedEntry.destinationRoute(context) }
    }
    if (categoryId == "network") {
        val downloadTarget = when (rawTarget) {
            "network.network_status.download_quality_format",
            "embedded.network.download_quality_format" -> "embedded.network.download_quality_format"
            "card.6.settings_download_status",
            "card.6.settings_download_quality" -> "card.6.settings_download_quality"
            else -> null
        }
        if (downloadTarget != null) {
            return { "settingsCategory/downloads?target=${Uri.encode(downloadTarget)}" }
        }
    }
    return null
}

internal class SettingsCategorySearchTarget(
    private val rawId: String,
    val id: String,
    val entry: SettingsEntryTarget?,
    val requiresExpandedPlayer: Boolean,
) {
    val needsQuickPicks: Boolean
        get() = id != rawId && (rawId == "ai.quick_picks.tips" || rawId == "ai.quick_picks.quick_selection_type")
}

internal suspend fun resolveSettingsCategorySearchTarget(
    context: Context,
    preferences: SharedPreferences,
    rawTarget: String,
    isLandscape: Boolean,
): SettingsCategorySearchTarget {
    val requiresExpandedPlayer = rawTarget in expandedArtworkTargets && !isLandscape &&
        preferences.getBoolean(showthumbnailKey, true) &&
        preferences.getEnum(playerTypeKey, PlayerType.Essential) == PlayerType.Modern &&
        !preferences.getBoolean(expandedplayerKey, false) &&
        !preferences.getBoolean(expandedplayertoggleKey, false) &&
        "expanded_player" !in readPlayerActionBarTopSlots(preferences)
    val requestedTarget = if (requiresExpandedPlayer) {
        "nested.appearance.player_action_bar.player_action_bar_buttons.1.expanded_player"
    } else when (rawTarget) {
        "appearance.player_presets_and_layout.icon_like_button" -> "appearance.timeline_and_controls.icon_like_button"
        "network.network_status.image_quality_format" -> "network.quality.image_quality_format"
        "network.network_status.audio_quality_format" -> "network.quality.audio_quality_format"
        "network.network_status.download_quality_format" -> "embedded.network.download_quality_format"
        "card.6.network_status" -> "card.6.quality"
        "card.6.settings_download_status" -> "card.6.settings_download_quality"
        "card.4.cache" -> settingsCardTargetId(context, 4, R.string.storage_breakdown_title)
        "card.4.auto_backup_title" -> "embedded.auto_backup.section"
        "card.7.on_device" -> "other.on_device.section"
        "ai.quick_picks.tips", "ai.quick_picks.quick_selection_type" -> {
            val prefs = context.preferences
            val showTips = prefs.getBoolean(showTipsKey, true)
            if (prefs.getBoolean(enableQuickPicksPageKey, true) && !showTips) {
                SettingsNestedEntryTargets.firstOrNull {
                    it.nestedDestination?.openerId == "ai.quick_picks.quick_picks_content" &&
                        it.nestedDestination.itemId == "tips"
                }?.id ?: rawTarget
            } else rawTarget
        }
        else -> rawTarget
    }
    return SettingsCategorySearchTarget(
        rawTarget, requestedTarget, findSettingsEntryTarget(context, requestedTarget), requiresExpandedPlayer,
    )
}

internal class SettingsSearchCard(
    val id: String,
    val hiddenQuickPicksTarget: Boolean,
    val hiddenCoverLyricsTarget: Boolean,
    val hiddenFullscreenLyricsTarget: Boolean,
    val youtubeSyncTarget: Boolean,
    val youtubePrerequisite: SearchPrerequisite?,
    val coverBackgroundAllowsVisibility: Boolean,
)

internal fun settingsSearchCard(
    context: Context,
    preferences: SharedPreferences,
    categoryId: String,
    parentTarget: String,
    target: SettingsCategorySearchTarget,
    hasCardRow: (String) -> Boolean,
): SettingsSearchCard {
    val requestedTarget = target.id
    val entry = target.entry
    val hiddenQuickPicksTarget = isQuickPicksHidden(context, requestedTarget, entry)
    val originalCardId = entry?.let { settingsCardTargetId(context, it.tab, it.cardTitleRes) }
        ?: requestedTarget.takeIf { it.startsWith("card.") }
        ?: parentTarget
    val coverVisible = context.preferences.getBoolean(showthumbnailKey, true)
    val hiddenCoverLyricsTarget = isCoverLyricsHidden(categoryId, coverVisible, requestedTarget)
    val hiddenFullscreenLyricsTarget = isFullscreenLyricsHidden(context, categoryId, coverVisible, originalCardId)
    val syncOverviewCard = settingsCardTargetId(context, 5, R.string.sync_data_with_ytm_account)
    val youtubeSyncTarget = isYoutubeSyncTarget(
        context = context,
        categoryId = categoryId,
        requestedTarget = requestedTarget,
        originalCardId = originalCardId,
        syncOverviewCard = syncOverviewCard,
    )
    val youtubePrerequisite = youtubeCardPrerequisite(context, youtubeSyncTarget, requestedTarget, syncOverviewCard)
    val coverBackgroundAllowsVisibility =
        preferences.getEnum(playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient) == PlayerBackgroundColors.BlurredCoverColor
    val cardId = when {
        hiddenQuickPicksTarget -> settingsCardTargetId(context, 3, R.string.settings_section_home_visibility_title)
        hiddenCoverLyricsTarget -> settingsCardTargetId(
            context, 2, if (coverBackgroundAllowsVisibility) R.string.settings_player_artwork_section_title
            else R.string.settings_player_background_section_title,
        )
        hiddenFullscreenLyricsTarget -> settingsCardTargetId(context, 2, R.string.lyrics_title)
        youtubePrerequisite != null -> settingsCardTargetId(
            context, 5, if (youtubePrerequisite.target == YouTubeSyncMasterTarget) R.string.sync_data_with_ytm_account
            else R.string.settings_youtube_music_title,
        )
        youtubeSyncTarget && !hasCardRow(originalCardId) ->
            syncOverviewCard
        else -> originalCardId
    }
    return SettingsSearchCard(
        cardId, hiddenQuickPicksTarget, hiddenCoverLyricsTarget, hiddenFullscreenLyricsTarget,
        youtubeSyncTarget, youtubePrerequisite, coverBackgroundAllowsVisibility,
    )
}

internal fun isCategorySearchResetTarget(requestedTarget: String, resetScopes: List<Int>): Boolean =
    requestedTarget == SettingsResetChooserTarget || requestedTarget == SettingsResetAllTarget ||
        requestedTarget == SettingsResetGlassTarget || requestedTarget == SettingsResetDownloadsTarget ||
        requestedTarget == SettingsResetListenTogetherTarget || requestedTarget == SettingsResetPlaybackTarget ||
        requestedTarget == SettingsResetPrivacyTarget || requestedTarget == SettingsResetRewindTarget ||
        (requestedTarget.startsWith("card.") && resetScopeForTarget(requestedTarget)?.let(resetScopes::contains) == true)

internal fun categorySearchPrerequisite(
    context: Context,
    preferences: SharedPreferences,
    target: SettingsCategorySearchTarget,
    card: SettingsSearchCard,
    unavailable: Boolean,
    hasTarget: (String) -> Boolean,
    isDeviceLibraryEnabled: () -> Boolean,
): SearchPrerequisite? {
    val requestedTarget = target.id
    return when {
        unavailable -> when {
            card.youtubePrerequisite != null -> card.youtubePrerequisite
            target.entry?.paletteTitleRes != null -> SearchPrerequisite(
                ThemeSettingsTarget, listOf(ColorPaletteName.Customized.textId),
            )
            card.hiddenQuickPicksTarget -> SearchPrerequisite("ai.tab_general.enable_quick_picks_page", listOf(R.string.common_state_on))
            card.hiddenCoverLyricsTarget -> if (card.coverBackgroundAllowsVisibility) {
                SearchPrerequisite(ShowCoverSettingsTarget, listOf(R.string.common_state_on))
            } else {
                SearchPrerequisite(BackgroundSettingsTarget, listOf(R.string.player_background_artwork_blurred_label))
            }
            requestedTarget == LyricsBackgroundSettingsTarget -> SearchPrerequisite(
                LyricsOnCoverSettingsTarget, listOf(R.string.common_state_on),
            )
            card.hiddenFullscreenLyricsTarget -> SearchPrerequisite(
                LyricsOnCoverSettingsTarget, listOf(R.string.common_state_off),
            )
            else -> settingsSearchPrerequisite(requestedTarget, preferences, hasTarget, isDeviceLibraryEnabled)
                ?: accountSearchPrerequisite(context, requestedTarget, hasTarget)
                ?: if (requestedTarget.startsWith("embedded.rewind.") &&
                    !DataStoreUtils.getBoolean(context, DataStoreUtils.KEY_REWIND_ENABLED, true)
                ) SearchPrerequisite(RewindMasterSettingsTarget, listOf(R.string.common_state_on)) else null
        }
        target.needsQuickPicks || target.requiresExpandedPlayer ->
            SearchPrerequisite(requestedTarget, listOf(R.string.common_state_on))
        else -> null
    }
}

internal fun categorySearchFallback(
    preferences: SharedPreferences,
    target: SettingsCategorySearchTarget,
    card: SettingsSearchCard,
    isLandscape: Boolean,
    hasTarget: (String) -> Boolean,
): String? {
    val requestedTarget = target.id
    return when {
        target.entry?.paletteTitleRes != null -> ThemeSettingsTarget
        requestedTarget == RewindNotificationSectionTarget || requestedTarget == "embedded.rewind.section.alerts" ->
            "embedded.rewind.section.summaries"
        requestedTarget.startsWith("embedded.rewind.") -> RewindMasterSettingsTarget
        card.hiddenFullscreenLyricsTarget || requestedTarget == LyricsBackgroundSettingsTarget -> LyricsOnCoverSettingsTarget
        requestedTarget.startsWith("other.on_device.") -> "other.on_device.enabled"
        card.youtubeSyncTarget -> YouTubeSyncMasterTarget
        else -> playerSettingsSearchFallback(requestedTarget, preferences, isLandscape)
            ?: appearanceBehaviorSearchFallback(requestedTarget, hasTarget)
    }
}

internal data class SettingsCategorySearchResults(
    val entries: List<SettingsEntryTarget>,
    val cards: List<SettingsCardRegistryEntry>,
    val exactInterfacePages: List<SettingsPageItem>,
    val otherInterfacePages: List<SettingsPageItem>,
)

internal fun List<SettingsEntryTarget>.resetTabs(): Set<Int> =
    mapNotNullTo(mutableSetOf()) { if (it.labelRes == R.string.settings_reset) it.tab else null }

internal fun settingsCategorySearchResults(
    context: Context,
    categoryId: String,
    query: String,
    isSearching: Boolean,
    profileShortcutIndex: SettingsEntrySearchIndex?,
    hasAudioPermission: Boolean?,
    countedLabels: Map<Int, String>,
    activeStorageProfileId: String?,
    selectedStorageProfileId: () -> String?,
): SettingsCategorySearchResults {
    val entryMatches = searchSettingsEntries(context, query, profileShortcutIndex, hasAudioPermission, countedLabels)
        .filter {
            it.destinationCategory(categoryId) == categoryId &&
                (activeStorageProfileId == null || it.availableForStorageProfile(selectedStorageProfileId(), activeStorageProfileId))
        }
    val resetEntryScopes = entryMatches.resetTabs()
    val matches = searchSettingsCardResults(context, query).filter {
        it.categoryId() == categoryId && (it.titleRes != R.string.settings_reset || it.tab !in resetEntryScopes)
    }
    val interfacePageMatches = if (categoryId == "interface" && isSearching) {
        searchSettingsPageItems(context, query).filter {
            it == SettingsGlassItem || it == SettingsThemeStoreItem || it.isThemeStoreCreatorPage()
        }
    } else emptyList()
    val exactInterfacePageMatches = interfacePageMatches.filter {
        normalizedSettingsText(context.getString(it.labelRes)) == normalizedSettingsText(query)
    }
    val otherInterfacePageMatches = interfacePageMatches - exactInterfacePageMatches.toSet()
    return SettingsCategorySearchResults(entryMatches, matches, exactInterfacePageMatches, otherInterfacePageMatches)
}

internal suspend fun revealSettingsStorageCleanupTarget(
    lifecycle: Lifecycle,
    registry: SettingsTargetRegistry,
    requestedTarget: String,
    isHandled: () -> Boolean,
    onHandled: () -> Unit,
    onUnavailable: () -> Unit,
) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        if (isHandled()) return@repeatOnLifecycle
        registry.storageEntryTarget = requestedTarget
        try {
            // Storage sampling also pauses outside RESUMED.
            val requester = withTimeoutOrNull(STORAGE_CLEANUP_SEARCH_TIMEOUT_MS) {
                snapshotFlow { registry.targets[requestedTarget] }.first { it != null }
            }
            onHandled()
            if (requester == null) {
                onUnavailable()
            } else {
                withFrameNanos { }
                requester.bringIntoView()
                registry.blink(requestedTarget)
            }
        } finally {
            registry.storageEntryTarget = null
        }
    }
}

private fun isQuickPicksHidden(
    context: Context,
    requestedTarget: String,
    entry: SettingsEntryTarget?,
): Boolean {
    val quickPicksCardId = settingsCardTargetId(context, 3, R.string.home_feed_title)
    val isQuickPicksContent = requestedTarget == quickPicksCardId ||
        (entry?.tab == 3 && entry.cardTitleRes == R.string.home_feed_title)
    return isQuickPicksContent && !context.preferences.getBoolean(enableQuickPicksPageKey, true)
}

private fun isCoverLyricsHidden(
    categoryId: String,
    coverVisible: Boolean,
    requestedTarget: String,
): Boolean {
    return categoryId == "player" && !coverVisible &&
        (requestedTarget == LyricsOnCoverSettingsTarget || requestedTarget == LyricsBackgroundSettingsTarget)
}

private fun isFullscreenLyricsHidden(
    context: Context,
    categoryId: String,
    coverVisible: Boolean,
    originalCardId: String,
): Boolean {
    return categoryId == "player" && coverVisible &&
        originalCardId == settingsCardTargetId(context, 2, R.string.settings_section_fullscreen_lyrics_title) &&
        context.preferences.getBoolean(showlyricsthumbnailKey, true)
}

private fun isYoutubeSyncTarget(
    context: Context,
    categoryId: String,
    requestedTarget: String,
    originalCardId: String,
    syncOverviewCard: String,
): Boolean {
    return categoryId == "youtube" && (requestedTarget.startsWith("accounts.autosync.") ||
        requestedTarget.startsWith("accounts.sync_import_from_youtube.") ||
        requestedTarget.startsWith("accounts.sync_push_to_youtube.") ||
        requestedTarget.startsWith("accounts.sync_data_with_ytm_account.") ||
        originalCardId in setOf(
            syncOverviewCard,
            settingsCardTargetId(context, 5, R.string.sync_imported_playlists_automatic_title),
            settingsCardTargetId(context, 5, R.string.sync_import_from_youtube),
            settingsCardTargetId(context, 5, R.string.sync_push_to_youtube),
        ))
}

private fun youtubeCardPrerequisite(
    context: Context,
    youtubeSyncTarget: Boolean,
    requestedTarget: String,
    syncOverviewCard: String,
): SearchPrerequisite? {
    return when {
        youtubeSyncTarget ->
            youtubeSyncSearchPrerequisite(context, requestedTarget != YouTubeSyncMasterTarget && requestedTarget != syncOverviewCard)
        requestedTarget == YouTubeBrowseTarget || requestedTarget == YouTubeSearchTarget ->
            youtubeAccountSearchPrerequisite(context)
        else -> null
    }
}
