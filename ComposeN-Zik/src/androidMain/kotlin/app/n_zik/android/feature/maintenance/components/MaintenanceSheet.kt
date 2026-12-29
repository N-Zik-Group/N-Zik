package app.n_zik.android.feature.maintenance.components

import java.util.Locale
import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.work.WorkInfo
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.core.formatting.percentLabel
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.metadata.downloadDisplayName
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.sync.syncStatus
import app.n_zik.android.design.buttons.icon.UiIconButton as IconButton
import app.n_zik.android.design.glass.menu.SampledMenuSheet
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.sheet.roundedMenuSheetShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.maintenance.logs.dialog.CopyLogsDialog
import app.n_zik.android.feature.maintenance.logs.dialog.CrashLogDialog
import app.n_zik.android.feature.maintenance.logs.dialog.DebugLogDialog
import app.n_zik.android.integration.discord.settings.DiscordRpcError
import app.n_zik.android.integration.discord.settings.DiscordRpcErrorState
import app.n_zik.android.updater.services.UpdateDownloadManager
import app.n_zik.android.updater.services.Updater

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
@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(UnstableApi::class)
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
    val readPhase = when {
        snap != null -> MaintenanceReadPhase.Ready
        snapshotReadFailed -> MaintenanceReadPhase.Unavailable
        else -> MaintenanceReadPhase.Pending
    }
    val content = maintenanceMenuContent(snap, readPhase, locale, onDismissRequest)

    // The menu handles its own background and opens partially expanded.
    SampledMenuSheet(
        showSheet = showSheet,
        onDismissRequest = onDismissRequest,
        modifier = modifier.statusBarsPadding(),
        containerColor = Color.Transparent,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        partiallyExpanded = true,
        shape = roundedMenuSheetShape(),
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

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun maintenanceMenuContent(
    snap: MaintenanceSnapshot?,
    readPhase: MaintenanceReadPhase,
    locale: Locale,
    onDismissRequest: () -> Unit,
): MaintenanceMenuContent {
    val context = LocalContext.current
    val palette = colorPalette()
    // The persistent header keeps these live observations active between sheet opens.
    val syncStatus by syncStatus.collectAsStateWithLifecycle()
    // Only downloads from this process session belong in the maintenance row.
    val downloads by MyDownloadHelper.sessionDownloads.collectAsStateWithLifecycle()
    val discordError by DiscordRpcErrorState.error.collectAsStateWithLifecycle()
    val updateState by UpdateDownloadManager.downloadState.collectAsStateWithLifecycle()
    // Aligned with the accounts card: running keeps the sheet's own wording (the snapshot
    // has no operation name); idle reuses the card's resources in the muted color
    val syncRow = syncRow(syncStatus.isRunning, System.currentTimeMillis(), snap?.lastSyncTime ?: 0L)
    val syncStatusText = syncRow.arg?.let { stringResource(syncRow.resId, it) } ?: stringResource(syncRow.resId)
    val syncRowColor = palette.rowColor(syncRow.color)
    val resources = LocalResources.current
    val cache = storageStatuses(context, snap)
    val session = downloadSessionRow(resources, downloads.values, snap?.downloadsPaused == true)
    // Expanded downloads detail: one line per download (title + state), alphabetical -
    // failed in RED, waiting/in-progress in accent, paused in blue, completed neutral
    val downloadDetails: @Composable () -> List<MaintenanceDetail> = {
        downloads.values.map { download ->
            val title = downloadDisplayName(download.request.data.decodeToString())
            val line = downloadDetailLine(title, download.state)
            MaintenanceDetail(
                name = line.titleResId?.let { stringResource(it) } ?: title.orEmpty(),
                stateLabel = stringResource(line.stateResId),
                color = palette.rowColor(line.color),
            )
        }.sortedBy { it.name.lowercase(Locale.ROOT) }
    }
    val jobs = jobStatuses(snap)
    val backup = backupSummaryRow(resources, snap, locale)
    val musicBrainz = musicBrainzStatus(snap)
    val youtube = youtubeStatus(snap)
    val together = togetherStatus(snap)
    val discord = discordStatusLabel(snap, discordError)
    val newVersionAvailable = Updater.availableRelease != null
    val updateRow = updateRow(BuildConfig.IS_AUTOUPDATE, newVersionAvailable, updateState)
    val updateStatus = updateRow.arg?.let { stringResource(updateRow.resId, it) } ?: stringResource(updateRow.resId)
    val updateColor = palette.rowColor(updateRow.color)
    val battery = batteryStatusLabel(snap)
    val crash = crashStatusLabel(snap)
    val debugStatus = debugStatusLabel(snap)
    val lastfmStatus = lastFmStatusLabel(snap)
    return MaintenanceMenuContent(
        readPhase = readPhase,
        syncStatus = syncStatusText,
        syncColor = syncRowColor,
        libraryStatus = cache.libraryStatus,
        dbSizeStatus = cache.dbSizeStatus,
        settingsStatus = cache.settingsStatus,
        imagesStatus = cache.imagesStatus,
        songCacheStatus = cache.songCacheStatus,
        downloadsCacheStatus = cache.downloadsCacheStatus,
        downloadsLiveStatus = session.text,
        downloadsLiveColor = palette.rowColor(session.color),
        downloadDetails = downloadDetails,
        jobsStatus = jobs.text,
        jobsColor = jobs.color,
        jobDetails = jobs.details,
        backupStatus = backup.text,
        backupColor = palette.rowColor(backup.color),
        mbStatus = musicBrainz.text,
        mbColor = musicBrainz.color,
        ytStatus = youtube.text,
        ytColor = youtube.color,
        ltStatus = together.text,
        ltColor = together.color,
        discordStatus = discord.text,
        discordColor = discord.color,
        updateStatus = updateStatus,
        updateColor = updateColor,
        batteryStatus = battery.text,
        batteryColor = battery.color,
        crashStatus = crash.text,
        crashColor = crash.color,
        crashViewVisible = snap?.lastCrash != null,
        debugStatus = debugStatus,
        debugButtonsVisible = snap?.debugLogsEnabled == true,
        onViewDebug = { onDismissRequest(); DebugLogDialog.showDialog() },
        lastfmStatus = lastfmStatus,
        lastfmColor = palette.textSecondary,
        onExportLogs = { onDismissRequest(); CopyLogsDialog.showDialogFor(0) },
        onViewCrash = { onDismissRequest(); CrashLogDialog.showDialog() },
        // The export dialog opens pre-selected on the crash option (the row's context)
        onExportCrash = { onDismissRequest(); CopyLogsDialog.showDialogFor(1) },
    )
}

internal enum class MaintenanceReadPhase { Ready, Pending, Unavailable }

private data class StorageStatuses(
    val libraryStatus: String,
    val dbSizeStatus: String,
    val settingsStatus: String,
    val imagesStatus: String,
    val songCacheStatus: String,
    val downloadsCacheStatus: String,
)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun storageStatuses(context: Context, snap: MaintenanceSnapshot?): StorageStatuses {
    val resources = LocalResources.current
    val libraryStatus = librarySummary(resources, snap?.libraryCounts, snap?.listenedSongs)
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
    return StorageStatuses(libraryStatus, dbSizeStatus, settingsStatus, imagesStatus, songCacheLabel(context), downloadsCacheStatus)
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun songCacheLabel(context: Context): String {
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
    return when {
        songCacheMaxPref == ExoPlayerDiskCacheMaxSize.Disabled -> stringResource(R.string.common_action_turn_off)
        songCacheSize == null -> stringResource(R.string.maintenance_no_data)
        else -> cacheUsedStatusText(context, songCacheSize, songCacheMax)
    }
}

private data class JobStatuses(
    val text: String,
    val color: Color,
    val details: @Composable () -> List<MaintenanceDetail>,
)

@Composable
private fun jobStatuses(snap: MaintenanceSnapshot?): JobStatuses {
    val palette = colorPalette()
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
    val jobDetails: @Composable () -> List<MaintenanceDetail> = {
        jobDetailLines(jobs).map { line ->
            val stateLabel = line.stateResId?.let { stringResource(it) }
            MaintenanceDetail(
                name = line.name,
                stateLabel = stateLabel,
                color = if (line.abnormal) palette.red else palette.textSecondary,
            )
        }
    }
    return JobStatuses(jobsStatus, jobsColor, jobDetails)
}

private data class StatusLabel(val text: String, val color: Color)

@Composable
private fun musicBrainzStatus(snap: MaintenanceSnapshot?): StatusLabel {
    val palette = colorPalette()
    val mbSeconds = snap?.mbRateLimitedSeconds ?: 0L
    // The app card shows the cooldown in minutes: round the seconds up to whole minutes
    val mbStatus = if (mbSeconds > 0L) {
        stringResource(R.string.maintenance_mb_rate_limited, mbCooldownMinutes(mbSeconds))
    } else {
        stringResource(R.string.maintenance_mb_ok)
    }
    val mbColor = if (mbSeconds > 0L) palette.red else palette.textSecondary
    return StatusLabel(mbStatus, mbColor)
}

@Composable
private fun youtubeStatus(snap: MaintenanceSnapshot?): StatusLabel {
    val palette = colorPalette()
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
    return StatusLabel(ytStatus, ytColor)
}

@Composable
private fun togetherStatus(snap: MaintenanceSnapshot?): StatusLabel {
    val palette = colorPalette()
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
    return StatusLabel(ltStatus, ltColor)
}

@Composable
private fun discordStatusLabel(snap: MaintenanceSnapshot?, discordError: DiscordRpcError?): StatusLabel {
    val palette = colorPalette()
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
    return StatusLabel(discordStatus, discordColor)
}

@Composable
private fun batteryStatusLabel(snap: MaintenanceSnapshot?): StatusLabel {
    val palette = colorPalette()
    val batteryOk = snap?.batteryOptimizationsIgnored == true
    val batteryStatus = stringResource(if (batteryOk) R.string.maintenance_battery_ok else R.string.maintenance_battery_warn)
    val batteryColor = if (batteryOk) palette.textSecondary else palette.blue
    return StatusLabel(batteryStatus, batteryColor)
}

@Composable
private fun crashStatusLabel(snap: MaintenanceSnapshot?): StatusLabel {
    val palette = colorPalette()
    val crash = snap?.lastCrash
    // Only complete crash blocks contribute to the count.
    val crashStatus = if (crash == null) {
        stringResource(R.string.maintenance_crash_none)
    } else {
        stringResource(R.string.maintenance_crash_occurred_count, snap.crashCount)
    }
    val crashColor = if (crash == null) palette.textSecondary else palette.red
    return StatusLabel(crashStatus, crashColor)
}

@Composable
private fun debugStatusLabel(snap: MaintenanceSnapshot?): String {
    val debugRow = debugLogsRow(
        snap?.debugLogsEnabled == true,
        snap?.debugLogFileAvailable == true,
    )
    return if (debugRow.restartNeeded) {
        // "On · restart needed": the log file only appears at the next startup
        "${stringResource(R.string.maintenance_debug_on)} · ${stringResource(R.string.maintenance_debug_restart_needed)}"
    } else {
        stringResource(debugRow.baseResId)
    }
}

@Composable
private fun lastFmStatusLabel(snap: MaintenanceSnapshot?): String {
    val lastfmAvailable = snap?.lastfmSessionAvailable == true
    // "Not connected" is neutral: red is reserved for genuinely broken states
    return if (lastfmAvailable) {
        stringResource(R.string.maintenance_lastfm_active)
    } else {
        stringResource(R.string.maintenance_not_connected)
    }
}
