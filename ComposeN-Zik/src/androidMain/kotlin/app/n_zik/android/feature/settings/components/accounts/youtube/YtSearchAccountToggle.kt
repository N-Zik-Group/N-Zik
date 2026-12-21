package app.n_zik.android.feature.settings.components.accounts.youtube

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.integration.youtubelogin.isYouTubeLoginEnabled
import app.n_zik.innertube.Innertube

/** SharedPreferences key of the "Use account for searches" toggle (Accounts tab). */
const val useLoginForSearchKey = "useLoginForSearch"

/** Displays the effective account policy without overwriting a paused preference. */
@Composable
fun YtSearchAccountToggle(
    isYouTubeLoginEnabled: Boolean,
    isLoggedIn: Boolean,
    searchQuery: String,
) {
    if (!isYouTubeLoginEnabled) return

    var useLoginForSearch by rememberPreference(useLoginForSearchKey, true)

    val historyPaused by rememberPreference(pauseSearchHistoryKey, false)
    val title = stringResource(R.string.settings_youtube_authenticated_search_label)
    val description = stringResource(R.string.settings_youtube_authenticated_search_description)
    // Trim the query so a stray edge space cannot hide the row on a near-match.
    val query = searchQuery.trim()
    if (
        query.isNotEmpty() &&
        !title.contains(query, true) &&
        !description.contains(query, true)
    ) return

    OtherSwitchSettingEntry(
        modifier = Modifier.settingsSearchTarget("embedded.youtube.use_account_for_searches"),
        title = title,
        text = when {
            !isLoggedIn -> stringResource(R.string.settings_youtube_connection_required_description)
            historyPaused -> stringResource(R.string.settings_youtube_search_paused_description)
            else -> description
        },
        isChecked = isLoggedIn && !historyPaused && useLoginForSearch,
        enabled = isLoggedIn && !historyPaused,
        onCheckedChange = {
            if (isLoggedIn && !historyPaused) {
                Innertube.useLoginForSearch = it
                useLoginForSearch = it
            }
        },
        icon = R.drawable.person
    )
}

/** Retain the listener for the lifetime of the profile bound to this process. */
internal fun searchPolicyListener(loggedIn: () -> Boolean) =
    SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == null || key == pauseSearchHistoryKey || key == useLoginForSearchKey) {
            Innertube.useLoginForSearch = loggedIn() && prefs.allowsAccountSearch()
        }
    }

/** Restores the search preference when YouTube login is enabled. */
fun applyUseLoginForSearch(context: Context, isLoginEnabled: Boolean = true) {
    Innertube.useLoginForSearch = isLoginEnabled && context.preferences.allowsAccountSearch()
}

/** Pausing history temporarily overrides the account choice without rewriting it. */
internal fun SharedPreferences.allowsAccountSearch(): Boolean {
    return getBoolean(useLoginForSearchKey, true) && !getBoolean(pauseSearchHistoryKey, false)
}
