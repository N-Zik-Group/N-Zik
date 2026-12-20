package app.n_zik.android.components.maintenance

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.MenuSectionTitle
import app.n_zik.android.components.settings.common.controls.settingsEntryEnter
import app.n_zik.android.components.settings.common.controls.settingsEntryExit
import app.n_zik.android.components.ui.header.clampedLabelMaxWidth
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.components.ui.loading.ShimmerSlot
import app.n_zik.android.ui.components.themed.ItemTextPlaceholder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.utils.conditional
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.shimmerEffect
import app.n_zik.android.components.ui.buttons.UiTextButton as TextButton

/** List detail-line indent: the ListMenu.Entry 32dp icon chip + its 12dp spacing. */
internal val detailListIndent = 44.dp

/** Width reference for a full cache at the largest custom limit. */
private const val CACHE_STATUS_WIDTH_REF = "9.3 GB used (100%)"

/** Display values and callbacks resolved by the sheet before rendering. */
internal class MaintenanceMenuContent(
    val readPhase: MaintenanceReadPhase,
    val syncStatus: String,
    val syncColor: Color,
    val libraryStatus: String,
    val dbSizeStatus: String,
    val settingsStatus: String,
    val imagesStatus: String,
    val songCacheStatus: String,
    val downloadsCacheStatus: String,
    val downloadsLiveStatus: String,
    val downloadsLiveColor: Color,
    val downloadDetails: List<DownloadDetail>,
    val jobsStatus: String,
    val jobsColor: Color,
    val jobDetails: List<JobDetail>,
    val backupStatus: String,
    val backupColor: Color,
    val mbStatus: String,
    val mbColor: Color,
    val ytStatus: String,
    val ytColor: Color,
    val ltStatus: String,
    val ltColor: Color,
    val discordStatus: String,
    val discordColor: Color,
    val updateStatus: String,
    val updateColor: Color,
    val batteryStatus: String,
    val batteryColor: Color,
    val crashStatus: String,
    val crashColor: Color,
    val crashViewVisible: Boolean,
    val onViewCrash: () -> Unit,
    val onExportCrash: () -> Unit,
    val debugStatus: String,
    // The debug row's View + Export buttons show only while the debug switch is ON
    // (off → no buttons; on but not restarted → the dialogs answer "Log unavailable")
    val debugButtonsVisible: Boolean,
    val onViewDebug: () -> Unit,
    val lastfmStatus: String,
    val lastfmColor: Color,
    val onExportLogs: () -> Unit,
)

/** Status displayed when a job row is expanded. */
internal data class JobDetail(
    val name: String,
    val stateLabel: String?,
    val color: Color,
)

/** Status displayed when a download row is expanded. */
internal data class DownloadDetail(
    val name: String,
    val stateLabel: String,
    val color: Color,
)

@Composable
internal fun ColumnScope.MaintenanceListContent(
    content: MaintenanceMenuContent,
    databaseSection: @Composable ColumnScope.(statusColumnWidth: Dp) -> Unit,
    jobsExpanded: Boolean,
    onToggleJobs: () -> Unit,
    downloadsExpanded: Boolean,
    onToggleDownloads: () -> Unit,
) {
    val palette = colorPalette()
    val isScrollingTextDisabled by rememberPreference(disableScrollingTextKey, false)
    // Size the shared column for the longest short status or a full cache result.
    val statusColumnWidth = maxOf(
        clampedLabelMaxWidth(stringResource(R.string.maintenance_not_connected), typography().xs),
        clampedLabelMaxWidth(CACHE_STATUS_WIDTH_REF, typography().xs),
    )

    databaseSection(statusColumnWidth)

    MenuSectionTitle(stringResource(R.string.maintenance_section_library_sync))
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_sync_ytm),
        icon = { SettingIcon(R.drawable.sync, palette.accent) },
        trailingContent = { StatusTrailing(content.syncStatus, content.syncColor, statusColumnWidth, if (content.syncColor == palette.accent) MaintenanceReadPhase.Ready else content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_library),
        icon = { SettingIcon(R.drawable.library, palette.accent) },
        trailingContent = { StatusTrailing(content.libraryStatus, palette.textSecondary, statusColumnWidth, content.readPhase) },
    )
    // Active profile's settings size (the profile sheet's Settings row source, labeled
    // "Settings size" like the "Database size" row)
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_settings_size),
        icon = { SettingIcon(R.drawable.settings, palette.accent) },
        trailingContent = { StatusTrailing(content.settingsStatus, palette.textSecondary, statusColumnWidth, content.readPhase) },
    )
    // DB file size: its own row (separated from the library counts)
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_db_size),
        icon = { SettingIcon(R.drawable.data_migration, palette.accent) },
        trailingContent = { StatusTrailing(content.dbSizeStatus, palette.textSecondary, statusColumnWidth, content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.metadata_musicbrainz_title),
        icon = { SettingIcon(R.drawable.globe, palette.accent) },
        trailingContent = { StatusTrailing(content.mbStatus, content.mbColor, statusColumnWidth, content.readPhase) },
    )

    MenuSectionTitle(stringResource(R.string.maintenance_section_caches_downloads))
    // Cache rows (the Data settings order): image, song, song download - each shows
    // "<size> used (<pct>%)" in the shared status column
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_image_cache),
        icon = { SettingIcon(R.drawable.image, palette.accent) },
        trailingContent = { StatusTrailing(content.imagesStatus, palette.textSecondary, statusColumnWidth, content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_song_cache),
        icon = { SettingIcon(R.drawable.music_file, palette.accent) },
        trailingContent = { StatusTrailing(content.songCacheStatus, palette.textSecondary, statusColumnWidth, content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_song_download_cache),
        icon = { SettingIcon(R.drawable.download, palette.accent) },
        trailingContent = { StatusTrailing(content.downloadsCacheStatus, palette.textSecondary, statusColumnWidth, content.readPhase) },
    )
    // Downloads: expandable row (chevron trailing, one line per download underneath)
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_downloads),
        icon = { SettingIcon(R.drawable.download, palette.accent) },
        modifier = maintenanceExpansionSemantics(downloadsExpanded),
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusTrailing(content.downloadsLiveStatus, content.downloadsLiveColor, statusColumnWidth)
                Icon(
                    painter = painterResource(if (downloadsExpanded) R.drawable.chevron_up else R.drawable.chevron_down),
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        onClick = onToggleDownloads,
    )
    AnimatedVisibility(
        visible = downloadsExpanded,
        enter = settingsEntryEnter,
        exit = settingsEntryExit,
    ) {
        if (content.downloadDetails.isEmpty()) {
            Text(
                text = stringResource(R.string.maintenance_downloads_none),
                style = typography().xs,
                color = palette.textSecondary,
                modifier = Modifier.fillMaxWidth()
                    .padding(start = detailListIndent)
                    .padding(vertical = 6.dp),
            )
        } else {
            Column {
                for (line in content.downloadDetails) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = detailListIndent)
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = line.name,
                            style = typography().xs,
                            color = line.color,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = line.stateLabel,
                            style = typography().xs,
                            color = line.color,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    MenuSectionTitle(stringResource(R.string.maintenance_section_jobs))
    // Jobs: expandable row (chevron trailing, ALL the jobs underneath - abnormal in RED)
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_jobs),
        icon = { SettingIcon(R.drawable.calendar, palette.accent) },
        modifier = maintenanceExpansionSemantics(jobsExpanded),
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusTrailing(content.jobsStatus, content.jobsColor, statusColumnWidth, content.readPhase)
                Icon(
                    painter = painterResource(if (jobsExpanded) R.drawable.chevron_up else R.drawable.chevron_down),
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        enabled = content.readPhase == MaintenanceReadPhase.Ready,
        onClick = onToggleJobs,
    )
    AnimatedVisibility(
        visible = jobsExpanded,
        enter = settingsEntryEnter,
        exit = settingsEntryExit,
    ) {
        if (content.jobDetails.isEmpty()) {
            Text(
                text = stringResource(R.string.maintenance_jobs_none),
                style = typography().xs,
                color = palette.textSecondary,
                modifier = Modifier.fillMaxWidth()
                    .padding(start = detailListIndent)
                    .padding(vertical = 6.dp),
            )
        } else {
            Column {
                for (line in content.jobDetails) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = detailListIndent)
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = line.name,
                            style = typography().xs,
                            color = line.color,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                        line.stateLabel?.let {
                            Text(
                                text = it,
                                style = typography().xs,
                                color = line.color,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

    MenuSectionTitle(stringResource(R.string.maintenance_section_services))
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_yt_session),
        icon = { SettingIcon(R.drawable.logo_youtube, palette.accent) },
        trailingContent = { StatusTrailing(content.ytStatus, content.ytColor, statusColumnWidth, content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.listen_together_title),
        icon = { SettingIcon(R.drawable.people, palette.accent) },
        trailingContent = { StatusTrailing(content.ltStatus, content.ltColor, statusColumnWidth, content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.settings_discord_title),
        icon = { SettingIcon(R.drawable.logo_discord, palette.accent) },
        trailingContent = { StatusTrailing(content.discordStatus, content.discordColor, statusColumnWidth, if (content.discordColor == palette.red) MaintenanceReadPhase.Ready else content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.settings_lastfm_title),
        icon = { SettingIcon(R.drawable.logo_lastfm, palette.accent) },
        trailingContent = { StatusTrailing(content.lastfmStatus, content.lastfmColor, statusColumnWidth, content.readPhase) },
    )

    MenuSectionTitle(stringResource(R.string.maintenance_section_system))
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_backup),
        icon = { SettingIcon(R.drawable.backup, palette.accent) },
        trailingContent = { StatusTrailing(content.backupStatus, content.backupColor, statusColumnWidth, content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_auto_update),
        icon = { SettingIcon(R.drawable.update, palette.accent) },
        trailingContent = { StatusTrailing(content.updateStatus, content.updateColor, statusColumnWidth) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_battery),
        icon = { SettingIcon(R.drawable.battery_opti, palette.accent) },
        trailingContent = { StatusTrailing(content.batteryStatus, content.batteryColor, statusColumnWidth, content.readPhase) },
    )
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_last_crash),
        icon = { SettingIcon(R.drawable.bugs, palette.accent) },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusTrailing(content.crashStatus, content.crashColor, statusColumnWidth, content.readPhase)
                if (content.crashViewVisible) {
                    TextButton(onClick = content.onViewCrash) {
                        Text(
                            text = stringResource(R.string.maintenance_log_view),
                            color = palette.accent,
                        )
                    }
                    TextButton(onClick = content.onExportCrash) {
                        Text(
                            text = stringResource(R.string.logs_action_export),
                            color = palette.accent,
                        )
                    }
                }
            }
        },
    )
    // Debug logs: View + Export live in the entry's trailing slot (the LT pattern) -
    // shown only while the debug switch is ON
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_debug_logs),
        icon = { SettingIcon(R.drawable.export_outline, palette.accent) },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Status dot like every other row (the status here is always neutral)
                Box(
                    modifier =
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(palette.textSecondary),
                )
                ShimmerSlot(content.readPhase == MaintenanceReadPhase.Pending, placeholder = {
                    ItemTextPlaceholder(null, typography().xs, modifier = Modifier.width(statusColumnWidth), width = 0.68f)
                }) {
                    Text(
                        text = if (content.readPhase == MaintenanceReadPhase.Unavailable) {
                            stringResource(R.string.common_load_failed)
                        } else content.debugStatus,
                        style = typography().xs,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .width(statusColumnWidth)
                            .conditional(!isScrollingTextDisabled) {
                                basicMarquee(iterations = Int.MAX_VALUE)
                            },
                    )
                }
                // A missing log file is handled by the dialogs.
                if (content.debugButtonsVisible) {
                    TextButton(onClick = content.onViewDebug) {
                        Text(
                            text = stringResource(R.string.maintenance_log_view),
                            color = palette.accent,
                        )
                    }
                    TextButton(onClick = content.onExportLogs) {
                        Text(
                            text = stringResource(R.string.logs_action_export),
                            color = palette.accent,
                        )
                    }
                }
            }
        },
    )
}

/** Shared status width and marquee for rows with a trailing status dot. */
@Composable
internal fun StatusTrailing(
    status: String,
    color: Color,
    columnWidth: Dp,
    readPhase: MaintenanceReadPhase = MaintenanceReadPhase.Ready,
) {
    val isScrollingTextDisabled by rememberPreference(disableScrollingTextKey, false)
    val statusColor = if (readPhase == MaintenanceReadPhase.Unavailable) colorPalette().textSecondary else color
    val dot = Modifier.size(8.dp).clip(CircleShape)
    ShimmerSlot(readPhase == MaintenanceReadPhase.Pending, placeholder = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Spacer(dot.shimmerEffect())
            Box(Modifier.width(columnWidth)) {
                ItemTextPlaceholder(null, typography().xs, width = 0.68f)
            }
        }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(dot.background(statusColor))
            Text(
                text = if (readPhase == MaintenanceReadPhase.Unavailable) stringResource(R.string.common_load_failed) else status,
                style = typography().xs,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(columnWidth).conditional(!isScrollingTextDisabled) {
                    basicMarquee(iterations = Int.MAX_VALUE)
                },
            )
        }
    }
}

    @Composable
    internal fun SettingIcon(@DrawableRes icon: Int, color: Color) {
        Box(
            modifier =
                Modifier
                    .size(32.dp)
                    .iconBadgeBackground(color.copy(alpha = 0.1f), uiRoundnessShape()),
            contentAlignment = Alignment.Center,
        ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(18.dp),
        )
    }
}
