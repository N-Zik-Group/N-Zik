package app.n_zik.android.design.header

import app.n_zik.android.core.debug.profileDiagnosticsDir
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.data.settings.logDebugEnabledKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.core.debug.purgeDebugLogs

/**
 * Reactive "DEBUG" badge for the app header (title = [HEADER_BADGE_REF_TITLE], which is
 * also the width reference capping every header badge).
 *
 * Only visible while debug logging is enabled. The preference is read live — this header
 * stays composed across the whole session, so a one-shot read would keep a stale value
 * after a flip in the settings or the burger menu.
 *
 * A tap toggles the preference with the same side effects as the burger menu item: a
 * "restart required" toast on enable, a purge of the debug log files on disable. Since the
 * badge is hidden while off, a tap on it can only ever disable the mode.
 *
 * @param modifier applied to the badge container
 */
@Composable
fun DebugLogsBadge(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var logDebugEnabled by rememberPreference(logDebugEnabledKey, false)

    if (!logDebugEnabled) return

    HeaderBadgeBox(
        text = HEADER_BADGE_REF_TITLE,
        color = colorPalette().red,
        onToggle = {
            logDebugEnabled = !logDebugEnabled
            if (logDebugEnabled) {
                Toaster.i(R.string.settings_restart_required_message)
            } else {
                purgeDebugLogs(profileDiagnosticsDir(context))
            }
        },
        modifier = modifier
    )
}
