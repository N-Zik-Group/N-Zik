package app.n_zik.android.feature.settings.components.common.categories

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import app.n_zik.android.R
import app.n_zik.android.data.ondevice.isDeviceLibraryEnabled
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.useSystemFontKey
import app.n_zik.android.feature.settings.components.common.index.ListenTogetherCustomServerTarget
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.index.settingsNestedDialog
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedDestination
import app.n_zik.android.feature.settings.components.common.reset.isSettingsResetDialogTarget
import app.n_zik.android.feature.settings.components.common.reset.resetScopeForTarget
import app.n_zik.android.feature.settings.components.common.search.AllSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.search.LocalMusicEnabledTarget
import app.n_zik.android.feature.settings.components.common.search.SearchPrerequisite
import app.n_zik.android.feature.settings.components.common.search.SettingsCategorySearchTarget
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchCard
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.feature.settings.components.common.search.categorySearchFallback
import app.n_zik.android.feature.settings.components.common.search.categorySearchPrerequisite
import app.n_zik.android.feature.settings.components.common.search.isCategorySearchResetTarget
import app.n_zik.android.feature.settings.components.common.search.resolveSettingsCategorySearchTarget
import app.n_zik.android.feature.settings.components.common.search.revealSettingsStorageCleanupTarget
import app.n_zik.android.feature.settings.components.common.search.settingsSearchCard
import app.n_zik.android.feature.settings.components.common.search.settingsTargetPrerequisiteMessage
import app.n_zik.android.feature.settings.components.data.cleanup.isStorageCleanupSearchTarget

/** One navigation attempt. The rows and insets stay live while lazy items are composed. */
internal class SettingsCategoryNavigation(
    private val context: Context,
    private val lifecycle: Lifecycle,
    private val categoryId: String,
    private val isLandscape: Boolean,
    private val registry: SettingsTargetRegistry,
    private val rows: () -> List<Pair<Int, Int>>,
    private val settingsHeaderItems: Int,
    private val resetScopes: List<Int>,
    private val scroll: LazyListState,
    private val scrollOffset: () -> Int,
    private val showMessage: (String) -> Unit,
    private val unavailableMessage: String,
    private val isHandled: () -> Boolean,
    private val onHandled: () -> Unit,
    private val markTarget: (row: Boolean, localLibrary: Boolean) -> Unit,
) {
    private val latestRows get() = rows()

    suspend fun reveal(target: String, parentTarget: String) {
        val storageRoute = target.split('|', limit = 3)
        // Two layout frames include children and their initial conditional composition.
        withFrameNanos { }
        withFrameNanos { }
        val preferences = context.preferences
        val searchTarget = resolveSettingsCategorySearchTarget(context, preferences, storageRoute.first(), isLandscape)
        val requestedTarget = searchTarget.id
        val entry = searchTarget.entry
        val storageEntry = entry?.cardTitleRes == R.string.storage_breakdown_title
        val storageCleanupTarget = storageEntry && isStorageCleanupSearchTarget(requestedTarget)
        if (storageEntry && !registry.prepareStorageSearch(context, requestedTarget, storageRoute, storageCleanupTarget)) {
            onHandled()
            showMessage(unavailableMessage)
            return
        }
        val card = settingsSearchCard(context, preferences, categoryId, parentTarget, searchTarget) { id ->
            latestRows.any { (tab, title) -> settingsCardTargetId(context, tab, title) == id }
        }
        val item = positionCard(requestedTarget, parentTarget, card.id)
        if (isCategorySearchResetTarget(requestedTarget, resetScopes)) {
            onHandled()
            return
        }
        if (storageCleanupTarget) {
            revealSettingsStorageCleanupTarget(
                lifecycle = lifecycle,
                registry = registry,
                requestedTarget = requestedTarget,
                isHandled = isHandled,
                onHandled = onHandled,
                onUnavailable = { showMessage(unavailableMessage) },
            )
            return
        }
        val nested = entry?.nestedDestination.takeUnless { card.hiddenQuickPicksTarget }
        openDestinations(requestedTarget, storageEntry, entry, nested)
        val unavailable = isUnavailable(requestedTarget, card, preferences)
        val prerequisite = explainPrerequisite(preferences, searchTarget, card, unavailable, nested)
        val resolved = if (unavailable) {
            revealPrerequisite(preferences, searchTarget, card, prerequisite)
        } else requestedTarget
        highlight(resolved, requestedTarget, item, card.id, unavailable, nested != null)
    }

    private suspend fun positionCard(requestedTarget: String, parentTarget: String, cardId: String): Int? {
        val row = latestRows.indexOfFirst { (tab, title) ->
            settingsCardTargetId(context, tab, title) == cardId
        }
        val item = when {
            isSettingsResetDialogTarget(requestedTarget) || resetScopeForTarget(parentTarget) != null -> latestRows.size + settingsHeaderItems
            row >= 0 -> row + settingsHeaderItems
            else -> null
        }
        if (item != null) {
            // Lazy cards must be composed before exact-row availability can be evaluated.
            scroll.scrollToItem(item, scrollOffset = scrollOffset())
            withFrameNanos { }
            withFrameNanos { }
        }
        return item
    }

    private suspend fun awaitTarget(id: String) = withTimeoutOrNull(1500) {
        snapshotFlow { registry.targets[id] }.first { it != null }
    }

    private suspend fun openDestinations(
        requestedTarget: String,
        storageEntry: Boolean,
        entry: SettingsEntryTarget?,
        nested: SettingsNestedDestination?,
    ) {
        if (requestedTarget == ListenTogetherCustomServerTarget &&
            registry.targets.containsKey("embedded.listen_together.listen_together_server_url")
        ) {
            registry.sheetTarget = requestedTarget
            awaitTarget(requestedTarget)
        }
        if (storageEntry) awaitTarget(requestedTarget)
        if (nested != null && awaitTarget(nested.openerId) != null) {
            registry.nestedTarget = entry
            settingsNestedDialog(nested.dialogId)?.showDialog()
            awaitTarget(requestedTarget)
        }
    }

    private fun isUnavailable(
        requestedTarget: String,
        card: SettingsSearchCard,
        preferences: SharedPreferences,
    ): Boolean {
        val disabledFontTarget = requestedTarget == "ui.settings_use_font_type.settings_use_font_type" &&
            preferences.getBoolean(useSystemFontKey, false)
        return card.youtubePrerequisite != null || disabledFontTarget || card.hiddenFullscreenLyricsTarget ||
            card.hiddenCoverLyricsTarget || !registry.targets.containsKey(requestedTarget)
    }

    private fun explainPrerequisite(
        preferences: SharedPreferences,
        searchTarget: SettingsCategorySearchTarget,
        card: SettingsSearchCard,
        unavailable: Boolean,
        nested: SettingsNestedDestination?,
    ): SearchPrerequisite? {
        val requestedTarget = searchTarget.id
        if (unavailable && registry.sheetTarget == requestedTarget) registry.sheetTarget = null
        val searchPrerequisite = categorySearchPrerequisite(
            context, preferences, searchTarget, card, unavailable, registry.targets::containsKey,
        ) {
            val profileId = registry.storageProfileTarget?.id ?: getActiveProfile(context)
            context.isDeviceLibraryEnabled(profileId)
        }
        if (unavailable || searchTarget.needsQuickPicks || searchTarget.requiresExpandedPlayer) {
            if (unavailable && nested != null) {
                settingsNestedDialog(nested.dialogId)?.hideDialog()
                registry.nestedTarget = null
            }
            showMessage(
                settingsTargetPrerequisiteMessage(
                    context, requestedTarget, searchPrerequisite, unavailable, unavailableMessage,
                ),
            )
        }
        return searchPrerequisite
    }

    private suspend fun revealPrerequisite(
        preferences: SharedPreferences,
        searchTarget: SettingsCategorySearchTarget,
        card: SettingsSearchCard,
        searchPrerequisite: SearchPrerequisite?,
    ): String {
        val prerequisite = searchPrerequisite?.target ?: categorySearchFallback(
            preferences, searchTarget, card, isLandscape, registry.targets::containsKey,
        )
        if (prerequisite != null && prerequisite !in registry.targets) {
            val prerequisiteEntry = AllSettingsEntryTargets.firstOrNull { it.id == prerequisite }
            val prerequisiteRow = latestRows.indexOfFirst { (tab, title) ->
                prerequisiteEntry != null && prerequisiteEntry.tab == tab && prerequisiteEntry.cardTitleRes == title
            }
            if (prerequisiteRow >= 0) {
                scroll.scrollToItem(prerequisiteRow + settingsHeaderItems, scrollOffset = scrollOffset())
                withFrameNanos { }
            }
        }
        return prerequisite?.takeIf(registry.targets::containsKey) ?: card.id
    }

    private suspend fun highlight(
        resolved: String,
        requestedTarget: String,
        item: Int?,
        cardId: String,
        unavailable: Boolean,
        nested: Boolean,
    ) {
        withFrameNanos { }
        val requester = registry.targets[resolved]
        if (requester != null) {
            // A tall card is already positioned by the list. Bringing the full card into view
            // again can move its header behind the overlay to reveal more of its body.
            if (item == null || resolved != cardId) {
                val useClearance = unavailable || (!nested && registry.sheetTarget != requestedTarget)
                markTarget(useClearance, unavailable && resolved == LocalMusicEnabledTarget)
                try {
                    requester.bringIntoView()
                } finally {
                    markTarget(false, false)
                }
            }
        }
        // The destination stays on the back stack after a search hit. Restore its scroll and dialogs as-is.
        onHandled()
        if (requester != null) registry.blink(resolved)
    }
}
