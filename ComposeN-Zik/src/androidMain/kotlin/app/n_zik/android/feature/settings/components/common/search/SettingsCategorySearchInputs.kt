package app.n_zik.android.feature.settings.components.common.search

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalConfiguration
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import kotlinx.coroutines.withContext
import app.n_zik.android.feature.settings.components.common.index.aboutContributorSearchLabels

@Composable
internal fun resolveSettingsCategorySearch(
    context: Context,
    categoryId: String,
    query: String,
    isSearching: Boolean,
    selectedStorageProfileId: () -> String?,
): SettingsCategorySearchResults {
    val profileShortcutIndex = if (categoryId == "system") rememberProfileShortcutSettingsIndex(context) else null
    val hasAudioPermission = if (categoryId == "data") rememberSettingsAudioPermission(context) else null
    val configuration = LocalConfiguration.current
    val countedLabels by produceState(emptyMap(), categoryId, context, configuration) {
        if (categoryId == "about") {
            value = withContext(NzikDispatchers.DATA) { aboutContributorSearchLabels(context) }
        }
    }
    val activeStorageProfileId = if (categoryId == "data") getActiveProfile(context) else null
    return settingsCategorySearchResults(
        context = context,
        categoryId = categoryId,
        query = query,
        isSearching = isSearching,
        profileShortcutIndex = profileShortcutIndex,
        hasAudioPermission = hasAudioPermission,
        countedLabels = countedLabels,
        activeStorageProfileId = activeStorageProfileId,
        selectedStorageProfileId = selectedStorageProfileId,
    )
}

@Composable
internal fun SettingsCategorySearchEmptyFeedback(query: String, results: SettingsCategorySearchResults) {
    SettingsSearchEmptyFeedback(
        query,
        results.entries.isEmpty() && results.cards.isEmpty() &&
            results.exactInterfacePages.isEmpty() && results.otherInterfacePages.isEmpty(),
    )
}
