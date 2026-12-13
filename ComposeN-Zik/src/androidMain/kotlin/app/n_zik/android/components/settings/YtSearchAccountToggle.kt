package app.n_zik.android.components.settings

import app.n_zik.android.components.settings.common.settingsSearchTarget

import androidx.compose.ui.Modifier

import android.content.Context
import android.content.SharedPreferences
import app.n_zik.android.utils.pauseSearchHistoryKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.components.settings.common.OtherSwitchSettingEntry
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.R
import app.n_zik.innertube.Innertube

/** SharedPreferences key of the "Use account for searches" toggle (Accounts tab). */
const val useLoginForSearchKey = "useLoginForSearch"

/**
 * "Use account for searches" row of the Accounts tab, embedded directly under the
 * "Login for Browse" row.
 *
 * ON (default): searches are sent with the connected account's credentials. OFF: every
 * search (automatic metadata lookups and the user's online search alike) is sent as a
 * guest — no account cookie, no auth headers, no dataSyncId — so it stays out of the
 * account's YouTube search history and suggestions.
 *
 * Hidden when the YouTube login is disabled, greyed out (with a "connect first" hint)
 * when the login is enabled but no account is connected — like the row above it.
 *
 * @param isYouTubeLoginEnabled whether the YouTube login is enabled at all; renders
 *   nothing when false.
 * @param isLoggedIn whether a YouTube account is currently connected; the row is
 *   disabled (and never writes the preference) when false.
 * @param searchQuery the Accounts tab search filter — hides the row when it matches
 *   neither the title nor the description.
 */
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
        text = if (!isLoggedIn) stringResource(R.string.settings_youtube_connection_required_description) else description,
        isChecked = isLoggedIn && useLoginForSearch,
        enabled = isLoggedIn,
        onCheckedChange = {
            // OtherSwitchSettingEntry's inner Switch does not receive `enabled`, so a
            // semantic (accessibility) click can still fire this on the greyed-out row
//
            // — never write the preference (or the in-memory flag) while logged out.
            if (isLoggedIn) {
                Innertube.useLoginForSearch = it && !historyPaused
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
