package app.n_zik.android.feature.maintenance.components

import app.n_zik.android.design.buttons.UiTextButton as TextButton
import app.n_zik.android.design.icons.MenuSettingBadge
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.feature.settings.components.common.controls.settingsEntryEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsEntryExit
import app.n_zik.android.design.header.clampedLabelMaxWidth
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.layout.modifiers.shimmerEffect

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
    val downloadDetails: @Composable () -> List<MaintenanceDetail>,
    val jobsStatus: String,
    val jobsColor: Color,
    val jobDetails: @Composable () -> List<MaintenanceDetail>,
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

/** Jobs without a state label and downloads share the same expanded row. */
internal data class MaintenanceDetail(
    val name: String,
    val stateLabel: String?,
    val color: Color,
)

@Composable
private fun MaintenanceStatusRow(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    status: String,
    color: Color,
    width: Dp,
    phase: MaintenanceReadPhase = MaintenanceReadPhase.Ready,
) {
    val accent = colorPalette().accent
    ListMenu.Entry(
        text = stringResource(label),
        icon = { SettingIcon(icon, accent) },
        trailingContent = { StatusTrailing(status, color, width, phase) },
    )
}

@Composable
private fun ColumnScope.ExpandableMaintenanceRow(
    @StringRes label: Int,
    @DrawableRes icon: Int,
    @StringRes emptyLabel: Int,
    status: String,
    color: Color,
    width: Dp,
    expanded: Boolean,
    onToggle: () -> Unit,
    details: @Composable () -> List<MaintenanceDetail>,
    phase: MaintenanceReadPhase = MaintenanceReadPhase.Ready,
) {
    val palette = colorPalette()
    ListMenu.Entry(
        text = stringResource(label),
        icon = { SettingIcon(icon, palette.accent) },
        modifier = maintenanceExpansionSemantics(expanded),
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusTrailing(status, color, width, phase)
                Icon(
                    painter = painterResource(if (expanded) R.drawable.chevron_up else R.drawable.chevron_down),
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        enabled = phase == MaintenanceReadPhase.Ready,
        onClick = onToggle,
    )
    AnimatedVisibility(visible = expanded, enter = settingsEntryEnter, exit = settingsEntryExit) {
        val lines = details()
        if (lines.isEmpty()) {
            Text(
                text = stringResource(emptyLabel),
                style = typography().xs,
                color = palette.textSecondary,
                modifier = Modifier.fillMaxWidth()
                    .padding(start = detailListIndent)
                    .padding(vertical = 6.dp),
            )
        } else {
            Column {
                for (line in lines) MaintenanceDetailRow(line.name, line.stateLabel, line.color)
            }
        }
    }
}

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
    MaintenanceStatusRow(
        R.string.maintenance_sync_ytm, R.drawable.sync,
        content.syncStatus, content.syncColor, statusColumnWidth,
        if (content.syncColor == palette.accent) MaintenanceReadPhase.Ready else content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.maintenance_library, R.drawable.library,
        content.libraryStatus, palette.textSecondary, statusColumnWidth, content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.maintenance_settings_size, R.drawable.settings,
        content.settingsStatus, palette.textSecondary, statusColumnWidth, content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.maintenance_db_size, R.drawable.data_migration,
        content.dbSizeStatus, palette.textSecondary, statusColumnWidth, content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.metadata_musicbrainz_title, R.drawable.globe,
        content.mbStatus, content.mbColor, statusColumnWidth, content.readPhase,
    )

    MenuSectionTitle(stringResource(R.string.maintenance_section_caches_downloads))
    MaintenanceStatusRow(
        R.string.maintenance_image_cache, R.drawable.image,
        content.imagesStatus, palette.textSecondary, statusColumnWidth, content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.maintenance_song_cache, R.drawable.music_file,
        content.songCacheStatus, palette.textSecondary, statusColumnWidth, content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.maintenance_song_download_cache, R.drawable.download,
        content.downloadsCacheStatus, palette.textSecondary, statusColumnWidth, content.readPhase,
    )
    ExpandableMaintenanceRow(
        R.string.maintenance_downloads, R.drawable.download, R.string.maintenance_downloads_none,
        content.downloadsLiveStatus, content.downloadsLiveColor, statusColumnWidth,
        downloadsExpanded, onToggleDownloads, content.downloadDetails,
    )

    MenuSectionTitle(stringResource(R.string.maintenance_section_jobs))
    ExpandableMaintenanceRow(
        R.string.maintenance_jobs, R.drawable.calendar, R.string.maintenance_jobs_none,
        content.jobsStatus, content.jobsColor, statusColumnWidth,
        jobsExpanded, onToggleJobs, content.jobDetails, content.readPhase,
    )

    MenuSectionTitle(stringResource(R.string.maintenance_section_services))
    MaintenanceStatusRow(
        R.string.maintenance_yt_session, R.drawable.logo_youtube,
        content.ytStatus, content.ytColor, statusColumnWidth, content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.listen_together_title, R.drawable.people,
        content.ltStatus, content.ltColor, statusColumnWidth, content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.settings_discord_title, R.drawable.logo_discord,
        content.discordStatus, content.discordColor, statusColumnWidth,
        if (content.discordColor == palette.red) MaintenanceReadPhase.Ready else content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.settings_lastfm_title, R.drawable.logo_lastfm,
        content.lastfmStatus, content.lastfmColor, statusColumnWidth, content.readPhase,
    )

    MenuSectionTitle(stringResource(R.string.maintenance_section_system))
    MaintenanceStatusRow(
        R.string.maintenance_backup, R.drawable.backup,
        content.backupStatus, content.backupColor, statusColumnWidth, content.readPhase,
    )
    MaintenanceStatusRow(
        R.string.maintenance_auto_update, R.drawable.update,
        content.updateStatus, content.updateColor, statusColumnWidth,
    )
    MaintenanceStatusRow(
        R.string.maintenance_battery, R.drawable.battery_opti,
        content.batteryStatus, content.batteryColor, statusColumnWidth, content.readPhase,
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
    ListMenu.Entry(
        text = stringResource(R.string.maintenance_debug_logs),
        icon = { SettingIcon(R.drawable.export_outline, palette.accent) },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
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
    internal fun SettingIcon(@DrawableRes icon: Int, color: Color) = MenuSettingBadge(icon, color)

@Composable
private fun MaintenanceDetailRow(name: String, stateLabel: String?, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .padding(start = detailListIndent)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = typography().xs,
            color = color,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        stateLabel?.let {
            Text(
                text = it,
                style = typography().xs,
                color = color,
                maxLines = 1,
            )
        }
    }
}
