package app.n_zik.android.feature.settings.components.common.updates

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.styling.typography
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.data.settings.lastUpdateCheckKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.registry.SettingsPageItem

/** Opens release notes on every build and shows the appropriate updater status. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun UpdateRow(
    item: SettingsPageItem,
    onItemSelected: (SettingsPageItem) -> Unit,
    testTag: String = "settings_global_update",
    location: String = "",
) {
    val autoUpdate = hasAutoUpdate()
    OtherSettingsEntry(
        title = stringResource(item.labelRes),
        text = location,
        icon = item.iconRes,
        modifier = Modifier.testTag(testTag),
        onClick = { onItemSelected(item) },
        trailingContent = {
            if (autoUpdate) {
                UpdateRowTrailingStatus()
            } else {
                BasicText(
                    text = stringResource(R.string.updates_manual_update_install_source_message),
                    style = typography().xxs.secondary,
                    modifier = Modifier
                        .widthIn(max = 120.dp)
                        .testTag("settings_global_update_blocked_message")
                        .basicMarquee(iterations = Int.MAX_VALUE)
                )
            }
        }
    )
}

/** Release status and last-check date, constrained to the trailing column. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UpdateRowTrailingStatus() {
    val release = Updater.githubRelease
    val hasUpdate = release != null && Updater.availableRelease === release
    val status = stringResource(
        when {
            Updater.noCompatibleRelease -> R.string.updates_no_update_available
            release == null -> R.string.audio_quality_format_unknown
            hasUpdate -> R.string.updates_available
            else -> R.string.updates_up_to_date
        }
    )
    val lastCheckTime by rememberPreference(lastUpdateCheckKey, 0L)
    val context = LocalContext.current
    val lastCheck = if (lastCheckTime > 0) {
        val sdf = remember { SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()) }
        context.getString(R.string.updates_last_check_format, sdf.format(Date(lastCheckTime)))
    } else {
        context.getString(R.string.updates_never_checked)
    }
    BasicText(
        text = stringResource(R.string.updates_status_and_last_check, status, lastCheck),
        style = typography().xxs.secondary,
        modifier = Modifier
            .widthIn(max = 150.dp)
            .testTag("settings_global_update_status")
            .basicMarquee(iterations = Int.MAX_VALUE)
    )
}
