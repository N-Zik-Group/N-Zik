package app.n_zik.android.components.maintenance

import java.util.Locale

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.work.WorkInfo
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.logs.CopyLogsDialog
import app.n_zik.android.components.dialog.logs.CrashLogDialog
import app.n_zik.android.components.dialog.logs.DebugLogDialog
import app.n_zik.android.components.glass.SampledMenuSheet
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.ui.UiIconButton as IconButton
import app.n_zik.android.core.backup.BackupManager
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.download.utils.downloadDisplayName
import app.n_zik.android.enums.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.extensions.discord.DiscordRpcError
import app.n_zik.android.extensions.discord.DiscordRpcErrorState
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.updater.services.UpdateDownloadManager
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.utils.exoPlayerCustomCacheKey
import app.n_zik.android.utils.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.utils.percentLabel
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.syncStatus

private const val TAG = "MaintenanceSheet"

@Composable
internal fun formatBytes(bytes: Long): String =
    Formatter.formatShortFileSize(LocalContext.current, bytes)

/** Uses the same usage label as Data settings, including the unlimited cache limit. */
@Composable
private fun cacheUsedStatusText(context: Context, usedBytes: Long, maxBytes: Long): String {
    val used = Formatter.formatShortFileSize(context, usedBytes)
    val limit = if (maxBytes > 0L) {
        percentLabel((usedBytes * 100 / maxBytes).toInt())
    } else {
        stringResource(R.string.common_limit_unlimited_label)
    }
    return stringResource(
        R.string.maintenance_cache_usage_status_format,
        used,
        stringResource(R.string.common_storage_used_suffix),
        limit,
    )
}

/**
 * Shows boot passes and subsystem statuses from the header and Settings.
 * @param renderLogsDialog Render the export dialog here when there is no persistent header.
 */
@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun MaintenanceSheet(
    showSheet: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    renderLogsDialog: Boolean = false,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val palette = colorPalette()

    var refreshTick by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf<MaintenanceSnapshot?>(null) }
    var snapshotReadFailed by remember { mutableStateOf(false) }
    var dedupExpanded by remember { mutableStateOf(false) }
    var convergenceExpanded by remember { mutableStateOf(false) }
    var dbCleanupExpanded by remember { mutableStateOf(false) }
    var downloadRevalidationExpanded by remember { mutableStateOf(false) }
    var downloadSelfHealExpanded by remember { mutableStateOf(false) }
    var jobsExpanded by remember { mutableStateOf(false) }
    var downloadsExpanded by remember { mutableStateOf(false) }

    // The persistent header keeps these live observations active between sheet opens.
    val syncStatus by syncStatus.collectAsStateWithLifecycle()
    // Only downloads from this process session belong in the maintenance row.
    val downloads by MyDownloadHelper.sessionDownloads.collectAsStateWithLifecycle()
    val discordError by DiscordRpcErrorState.error.collectAsStateWithLifecycle()
    val updateState by UpdateDownloadManager.downloadState.collectAsStateWithLifecycle()

    // Read at open + on refresh only (disk I/O inside runs on NzikDispatchers.DATA).
    LaunchedEffect(showSheet, refreshTick) {
        if (!showSheet) return@LaunchedEffect
        Timber.tag(TAG).d("Loading maintenance state")
        snapshotReadFailed = false
        try {
            snapshot = loadMaintenanceSnapshot(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag(TAG).w(error, "Failed to load the maintenance state")
            snapshotReadFailed = true
        }
    }

    val snap = snapshot
    // Aligned with the accounts card: running keeps the sheet's own wording (the snapshot
    // has no operation name); idle reuses the card's resources in the muted color
    val syncRow = syncRow(syncStatus.isRunning, System.currentTimeMillis(), snap?.lastSyncTime ?: 0L)
    val syncStatusText = syncRow.arg?.let { stringResource(syncRow.resId, it) } ?: stringResource(syncRow.resId)
    val syncRowColor = palette.rowColor(syncRow.color)
    val counts = snap?.libraryCounts
    val listened = snap?.listenedSongs
    // The DB file size has its own row (content.dbSizeStatus); the library row carries
    // only the counts, the listened subset right after the songs
    val libraryStatus = buildString {
        val parts = ArrayList<String>()
        if (counts != null) {
            parts.add(stringResource(R.string.maintenance_library_songs, counts[0]))
            if (listened != null) parts.add(stringResource(R.string.maintenance_library_listened, listened))
            parts.add(stringResource(R.string.maintenance_library_artists, counts[1]))
            parts.add(stringResource(R.string.maintenance_library_albums, counts[2]))
            parts.add(stringResource(R.string.maintenance_library_playlists, counts[3]))
        }
        if (parts.isEmpty()) parts.add(stringResource(R.string.maintenance_no_data))
        append(parts.joinToString(" · "))
    }
    val dbSizeStatus = snap?.dbSizeBytes?.let { formatBytes(it) }
        ?: stringResource(R.string.maintenance_no_data)
    // The active profile's settings size, the profile sheet's Settings row value
    val settingsStatus = snap?.settingsSizeBytes?.let { formatBytes(it) }
        ?: stringResource(R.string.maintenance_no_data)
    // Cache results use the same format as Data settings.
    val imagesCache = snap?.imagesCache
    val imagesStatus = if (imagesCache != null) {
        cacheUsedStatusText(context, imagesCache.first, imagesCache.second)
    } else {
        stringResource(R.string.maintenance_no_data)
    }
    val downloadsCache = snap?.downloadsCache
    val downloadsDisabled = snap?.downloadsCacheDisabled == true
    val downloadsCacheStatus = when {
        downloadsDisabled -> stringResource(R.string.common_action_turn_off)
        downloadsCache != null -> cacheUsedStatusText(context, downloadsCache.first, downloadsCache.second)
        else -> stringResource(R.string.maintenance_no_data)
    }
    // Song cache (the streaming playback cache, the DataSettings pattern): the size
    // comes from the bound player service, the max from the song cache setting
    val songCacheMaxPref by rememberPreference(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.`2GB`)
    val songCustomCacheMb by rememberPreference(exoPlayerCustomCacheKey, 32)
    val songCacheMax = if (songCacheMaxPref == ExoPlayerDiskCacheMaxSize.Custom) {
        songCustomCacheMb * 1_000L * 1_000L
    } else {
        songCacheMaxPref.bytes
    }
    val songCacheSize = LocalPlayerServiceBinder.current?.cache?.cacheSpace
    val songCacheStatus = when {
        songCacheMaxPref == ExoPlayerDiskCacheMaxSize.Disabled -> stringResource(R.string.common_action_turn_off)
        songCacheSize == null -> stringResource(R.string.maintenance_no_data)
        else -> cacheUsedStatusText(context, songCacheSize, songCacheMax)
    }
    // Downloads (session map - empty at process start; the pause flag comes from the persisted state)
    val downloadStates = downloads.values.map { it.state }
    val downloadsInProgress = downloadStates.count {
        it == Download.STATE_QUEUED || it == Download.STATE_DOWNLOADING || it == Download.STATE_RESTARTING
    }
    val downloadsCompleted = downloadStates.count { it == Download.STATE_COMPLETED }
    val downloadsFailed = downloadStates.count { it == Download.STATE_FAILED }
    val downloadsPaused = snap?.downloadsPaused == true
    val downloadsLiveStatus = when {
        downloads.isEmpty() -> stringResource(emptyDownloadSessionStatusRes(downloadsPaused))
        downloadsInProgress > 0 || downloadsCompleted > 0 || downloadsFailed > 0 || downloadsPaused -> buildString {
            val parts = ArrayList<String>()
            if (downloadsInProgress > 0) parts.add(stringResource(R.string.maintenance_downloads_in_progress, downloadsInProgress))
            if (downloadsCompleted > 0) parts.add(stringResource(R.string.maintenance_downloads_completed, downloadsCompleted))
            if (downloadsFailed > 0) parts.add(stringResource(R.string.maintenance_downloads_failed, downloadsFailed))
            if (downloadsPaused) parts.add(stringResource(R.string.maintenance_downloads_paused))
            append(parts.joinToString(" · "))
        }
        else -> stringResource(R.string.maintenance_no_data)
    }
    val downloadsLiveColor = when {
        downloadsFailed > 0 -> palette.red
        downloadsPaused -> palette.blue
        downloadsInProgress > 0 -> palette.accent
        else -> palette.textSecondary
    }
    // Expanded downloads detail: one line per download (title + state), alphabetical -
    // failed in RED, waiting/in-progress in accent, paused in blue, completed neutral
    val downloadDetails = downloads.values.map { download ->
        val title = downloadDisplayName(download.request.data.decodeToString())
        val line = downloadDetailLine(title, download.state)
        DownloadDetail(
            name = line.titleResId?.let { stringResource(it) } ?: (title.orEmpty()),
            stateLabel = stringResource(line.stateResId),
            color = palette.rowColor(line.color),
        )
    }.sortedBy { it.name.lowercase(Locale.ROOT) }
    val jobs = snap?.jobs
    val abnormal = jobs?.let { abnormalJobs(it) }.orEmpty()
    val anyJobRunning = jobs?.any { it.state == WorkInfo.State.RUNNING } == true
    val jobsStatus = when {
        jobs == null -> stringResource(R.string.maintenance_no_data)
        abnormal.isNotEmpty() -> pluralStringResource(R.plurals.maintenance_abnormal_job_count, abnormal.size, abnormal.size)
        else -> stringResource(R.string.maintenance_jobs_all_ok)
    }
    val jobsColor = when {
        abnormal.isNotEmpty() -> palette.red
        anyJobRunning -> palette.accent
        else -> palette.textSecondary
    }
    // Expanded jobs detail: ALL the jobs alphabetically; the abnormal ones in RED, the rest neutral
    val jobDetails = jobDetailLines(jobs).map { line ->
        val stateLabel = line.stateResId?.let { stringResource(it) }
        JobDetail(
            name = line.name,
            stateLabel = stateLabel,
            color = if (line.abnormal) palette.red else palette.textSecondary,
        )
    }
    val backupJob = snap?.backupJob
    val backupInterval = snap?.backupInterval ?: BackupManager.INTERVAL_NONE
    val backupStatus = buildString {
        val parts = ArrayList<String>()
        parts.add(
            stringResource(
                when (backupInterval) {
                    BackupManager.INTERVAL_HOURLY -> R.string.backup_auto_interval_hourly
                    BackupManager.INTERVAL_DAILY -> R.string.backup_auto_interval_daily
                    BackupManager.INTERVAL_WEEKLY -> R.string.backup_auto_interval_weekly
                    BackupManager.INTERVAL_MONTHLY -> R.string.backup_auto_interval_monthly
                    BackupManager.INTERVAL_CUSTOM -> R.string.backup_auto_interval_custom
                    else -> R.string.maintenance_backup_disabled
                },
            ),
        )
        val backupRunAt = backupJob?.runAtStartTime ?: 0L
        if (backupRunAt > 0L) parts.add(stringResource(R.string.maintenance_backup_next, formatTimestamp(backupRunAt, locale)))
        val backupState = backupJob?.state
        if (backupState != null) parts.add(stringResource(R.string.maintenance_backup_last, stringResource(workStateResId(backupState))))
        append(parts.joinToString(" · "))
    }
    val backupColor = when {
        backupJob?.state == WorkInfo.State.FAILED -> palette.red
        backupJob?.state == WorkInfo.State.RUNNING -> palette.accent
        backupInterval == BackupManager.INTERVAL_NONE -> palette.blue
        else -> palette.textSecondary
    }
    val mbSeconds = snap?.mbRateLimitedSeconds ?: 0L
    // The app card shows the cooldown in minutes: round the seconds up to whole minutes
    val mbStatus = if (mbSeconds > 0L) {
        stringResource(R.string.maintenance_mb_rate_limited, mbCooldownMinutes(mbSeconds))
    } else {
        stringResource(R.string.maintenance_mb_ok)
    }
    val mbColor = if (mbSeconds > 0L) palette.red else palette.textSecondary
    val ytSession = snap?.ytSession
    val ytStatus = when (ytSession) {
        MainApplication.CookieStatus.NOT_LOGGED_IN -> stringResource(R.string.maintenance_not_connected)
        MainApplication.CookieStatus.VALID -> stringResource(R.string.maintenance_yt_valid)
        MainApplication.CookieStatus.INVALID -> stringResource(R.string.maintenance_yt_invalid)
        MainApplication.CookieStatus.EXPIRED -> stringResource(R.string.maintenance_yt_expired)
        null -> stringResource(R.string.maintenance_no_data)
    }
    val ytColor = when (ytSession) {
        MainApplication.CookieStatus.INVALID,
        MainApplication.CookieStatus.EXPIRED,
            -> palette.red
        else -> palette.textSecondary
    }
    val lt = snap?.listenTogether
    val ltStateResId = lt?.stateResId
    val ltStateLine = if (ltStateResId != null) {
        stringResource(ltStateResId)
    } else {
        stringResource(R.string.maintenance_not_connected)
    }
    val ltRoleResId = lt?.roleResId
    val ltRoleLine = if (ltRoleResId != null) {
        stringResource(ltRoleResId)
    } else {
        null
    }
    val ltExtras = listOfNotNull(ltRoleLine, lt?.roomCode)
    val ltStatus = if (ltExtras.isEmpty()) ltStateLine else "$ltStateLine · ${ltExtras.joinToString(" · ")}"
    // Aligned with the ConnectionStatusCard: connecting/reconnecting are softened,
    // the not-connected states are muted, connected keeps the full accent
    val ltColor = palette.rowColor(ltColorKey(ltStateResId))
    val discordTokenConfigured = snap?.discordTokenConfigured == true
    val discordStatus = when (discordError) {
        null -> if (discordTokenConfigured) {
            stringResource(R.string.maintenance_discord_ok)
        } else {
            stringResource(R.string.maintenance_not_connected)
        }
        DiscordRpcError.INVALID_TOKEN -> stringResource(R.string.maintenance_discord_invalid_token)
        DiscordRpcError.RECONNECT_FAILED -> stringResource(R.string.maintenance_discord_reconnect_failed)
    }
    val discordColor = if (discordError == null) palette.textSecondary else palette.red
    // Use the same live release information as the About update card.
    val newVersionAvailable = Updater.githubRelease?.let { release ->
        Updater.isVersionNewer(release.tagName, BuildConfig.VERSION_NAME)
    } ?: false
    val updateRow = updateRow(BuildConfig.IS_AUTOUPDATE, newVersionAvailable, updateState)
    val updateStatus = updateRow.arg?.let { stringResource(updateRow.resId, it) } ?: stringResource(updateRow.resId)
    val updateColor = palette.rowColor(updateRow.color)
    val batteryOk = snap?.batteryOptimizationsIgnored == true
    val batteryStatus = stringResource(if (batteryOk) R.string.maintenance_battery_ok else R.string.maintenance_battery_warn)
    val batteryColor = if (batteryOk) palette.textSecondary else palette.blue
    val crash = snap?.lastCrash
    // Only complete crash blocks contribute to the count.
    val crashStatus = if (crash == null) {
        stringResource(R.string.maintenance_crash_none)
    } else {
        stringResource(R.string.maintenance_crash_occurred_count, snap?.crashCount ?: 0)
    }
    val crashColor = if (crash == null) palette.textSecondary else palette.red
    // The View + Export buttons show only when a crash block exists (no empty slot)
    val crashViewVisible = crash != null
    val debugRow = debugLogsRow(
        snap?.debugLogsEnabled == true,
        snap?.debugLogFileAvailable == true,
    )
    val debugStatus = if (debugRow.restartNeeded) {
        // "On · restart needed": the log file only appears at the next startup
        "${stringResource(R.string.maintenance_debug_on)} · ${stringResource(R.string.maintenance_debug_restart_needed)}"
    } else {
        stringResource(debugRow.baseResId)
    }
    val lastfmAvailable = snap?.lastfmSessionAvailable == true
    // "Not connected" is neutral: red is reserved for genuinely broken states
    val lastfmStatus = if (lastfmAvailable) {
        stringResource(R.string.maintenance_lastfm_active)
    } else {
        stringResource(R.string.maintenance_not_connected)
    }
    val lastfmColor = palette.textSecondary

    val content = MaintenanceMenuContent(
        readPhase = when {
            snap != null -> MaintenanceReadPhase.Ready
            snapshotReadFailed -> MaintenanceReadPhase.Unavailable
            else -> MaintenanceReadPhase.Pending
        },
        syncStatus = syncStatusText,
        syncColor = syncRowColor,
        libraryStatus = libraryStatus,
        dbSizeStatus = dbSizeStatus,
        settingsStatus = settingsStatus,
        imagesStatus = imagesStatus,
        songCacheStatus = songCacheStatus,
        downloadsCacheStatus = downloadsCacheStatus,
        downloadsLiveStatus = downloadsLiveStatus,
        downloadsLiveColor = downloadsLiveColor,
        downloadDetails = downloadDetails,
        jobsStatus = jobsStatus,
        jobsColor = jobsColor,
        jobDetails = jobDetails,
        backupStatus = backupStatus,
        backupColor = backupColor,
        mbStatus = mbStatus,
        mbColor = mbColor,
        ytStatus = ytStatus,
        ytColor = ytColor,
        ltStatus = ltStatus,
        ltColor = ltColor,
        discordStatus = discordStatus,
        discordColor = discordColor,
        updateStatus = updateStatus,
        updateColor = updateColor,
        batteryStatus = batteryStatus,
        batteryColor = batteryColor,
        crashStatus = crashStatus,
        crashColor = crashColor,
        crashViewVisible = crashViewVisible,
        debugStatus = debugStatus,
        debugButtonsVisible = snap?.debugLogsEnabled == true,
        onViewDebug = { onDismissRequest(); DebugLogDialog.showDialog() },
        lastfmStatus = lastfmStatus,
        lastfmColor = lastfmColor,
        onExportLogs = { onDismissRequest(); CopyLogsDialog.showDialogFor(0) },
        onViewCrash = { onDismissRequest(); CrashLogDialog.showDialog() },
        // The export dialog opens pre-selected on the crash option (the row's context)
        onExportCrash = { onDismissRequest(); CopyLogsDialog.showDialogFor(1) },
    )

    // The menu handles its own background and opens partially expanded.
    SampledMenuSheet(
        showSheet = showSheet,
        onDismissRequest = onDismissRequest,
        modifier = modifier.statusBarsPadding(),
        containerColor = Color.Transparent,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        partiallyExpanded = true,
        shape = (uiRoundnessShape() as? RoundedCornerShape)?.let {
            RoundedCornerShape(
                topStart = it.topStart,
                topEnd = it.topEnd,
                bottomStart = CornerSize(0.dp),
                bottomEnd = CornerSize(0.dp),
            )
        } ?: uiRoundnessShape(),
    ) {
        // Refresh rereads the snapshot without rerunning the boot passes.
        val refreshTrailing: (@Composable RowScope.() -> Unit)? = {
            IconButton(onClick = { refreshTick++ }) {
                Icon(
                    painter = painterResource(R.drawable.refresh),
                    contentDescription = stringResource(R.string.maintenance_refresh),
                    tint = palette.textSecondary,
                )
            }
        }
        ListMenu.Menu(
            title = stringResource(R.string.maintenance_title),
            headerTrailing = refreshTrailing,
        ) {
            if (snapshotReadFailed) {
                ListMenu.Entry(
                    text = stringResource(R.string.common_load_failed),
                    subtitle = stringResource(R.string.common_action_retry),
                    icon = { SettingIcon(R.drawable.refresh, palette.accent) },
                    onClick = { refreshTick++ },
                )
            }
            MaintenanceListContent(
                content = content,
                databaseSection = { statusColumnWidth ->
                    MaintenanceDatabaseSection(
                        snapshot = snap,
                        readPhase = content.readPhase,
                        statusColumnWidth = statusColumnWidth,
                        locale = locale,
                        sheetStatusColor = palette.textSecondary,
                        dedupExpanded = dedupExpanded,
                        onToggleDedup = { dedupExpanded = !dedupExpanded },
                        convergenceExpanded = convergenceExpanded,
                        onToggleConvergence = { convergenceExpanded = !convergenceExpanded },
                        dbCleanupExpanded = dbCleanupExpanded,
                        onToggleDbCleanup = { dbCleanupExpanded = !dbCleanupExpanded },
                        downloadRevalidationExpanded = downloadRevalidationExpanded,
                        onToggleDownloadRevalidation = { downloadRevalidationExpanded = !downloadRevalidationExpanded },
                        downloadSelfHealExpanded = downloadSelfHealExpanded,
                        onToggleDownloadSelfHeal = { downloadSelfHealExpanded = !downloadSelfHealExpanded },
                    )
                },
                jobsExpanded = jobsExpanded,
                onToggleJobs = { jobsExpanded = !jobsExpanded },
                downloadsExpanded = downloadsExpanded,
                onToggleDownloads = { downloadsExpanded = !downloadsExpanded },
            )
        }
        // The persistent header normally renders the singleton export dialog.
        if (renderLogsDialog) {
            CopyLogsDialog.Render()
        }
    }
}

internal enum class MaintenanceReadPhase { Ready, Pending, Unavailable }
