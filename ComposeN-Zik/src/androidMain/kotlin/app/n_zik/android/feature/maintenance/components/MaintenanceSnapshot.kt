package app.n_zik.android.feature.maintenance.components

import java.io.File

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.work.WorkManager
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext

import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.cache.configuredImageCacheBytes
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.debug.profileDiagnosticsDir
import app.n_zik.android.core.maintenance.MaintenanceConvergenceState
import app.n_zik.android.core.maintenance.MaintenanceDbCleanupState
import app.n_zik.android.core.maintenance.MaintenanceDedupState
import app.n_zik.android.core.maintenance.MaintenanceDownloadRevalidationState
import app.n_zik.android.core.maintenance.MaintenanceDownloadSelfHealState
import app.n_zik.android.core.maintenance.MaintenanceStateStore
import app.n_zik.android.core.permissions.isIgnoringBatteryOptimizations
import app.n_zik.android.data.backup.BackupManager
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profilePrefsFile
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.allDataDirs
import app.n_zik.android.data.profiles.storage.coilImageCacheDir
import app.n_zik.android.data.profiles.storage.downloadsDir
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.settingsProfileFor
import app.n_zik.android.data.profiles.storage.totalDirectorySize
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.logDebugEnabledKey
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.sync.getLastSyncTime
import app.n_zik.android.feature.listentogether.session.transport.ConnectionState
import app.n_zik.android.feature.listentogether.session.transport.ListenTogetherClient
import app.n_zik.android.feature.listentogether.session.transport.RoomRole
import app.n_zik.android.integration.lastfm.LastFmActions
import app.n_zik.android.integration.musicbrainz.MBMetadataHelper

private val CRASH_TIMESTAMP_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}")
private const val CRASH_STACKTRACE_MARKER = "Stacktrace:"

private data class CrashSummary(
    val last: Pair<String, String>?,
    val count: Int,
)

private fun crashSummary(content: String): CrashSummary {
    var nextContent: String? = null
    var stackLine: String? = null
    var hasMarker = false
    var last: Pair<String, String>? = null
    var count = 0
    for (line in content.lines().asReversed()) {
        // Count timestamps with a later marker, even if its first stack line was truncated.
        if (hasMarker && CRASH_TIMESTAMP_REGEX.containsMatchIn(line)) {
            count++
            if (last == null && stackLine != null) last = line to stackLine
        }
        if (line.trim() == CRASH_STACKTRACE_MARKER) {
            hasMarker = true
            stackLine = nextContent
        }
        if (line.isNotBlank() && !line.all { it == '=' }) nextContent = line.trim()
    }
    return CrashSummary(last, count)
}

internal fun parseLastCrashBlock(content: String): Pair<String, String>? = crashSummary(content).last

/** At boot only the count is needed. A timestamp counts if any later marker exists. */
internal fun countCrashBlocks(lines: Sequence<String>): Int {
    var timestamps = 0
    var completed = 0
    for (line in lines) {
        if (line.length >= 19 && line[4] == '-' && CRASH_TIMESTAMP_REGEX.containsMatchIn(line)) {
            timestamps++
        } else if (timestamps != completed && line.trim() == CRASH_STACKTRACE_MARKER) {
            completed = timestamps
        }
    }
    return completed
}

/** Captured on refresh without observing live state. */
internal data class ListenTogetherSnapshot(
    val stateResId: Int,
    val roleResId: Int?,
    val roomCode: String?,
)

/**
 * Everything the sheet needs, loaded ONCE at open (and again on "refresh") — no polling,
 * no background refresh. Disk I/O (crash log, WorkManager, DB counts, cache walks) runs
 * on [NzikDispatchers.DATA]; a failed chunk falls back to its placeholder ("No data")
 * instead of aborting the whole sheet.
 */
internal data class MaintenanceSnapshot(
    val dedup: MaintenanceDedupState? = null,
    val convergence: MaintenanceConvergenceState? = null,
    val dbCleanup: MaintenanceDbCleanupState? = null,
    val downloadRevalidation: MaintenanceDownloadRevalidationState? = null,
    val downloadSelfHeal: MaintenanceDownloadSelfHealState? = null,
    val lastSyncTime: Long = 0L,
    val libraryCounts: IntArray? = null, // [songs, artists, albums, playlists]
    /** distinct library songs with at least one playback event, null when the read failed. */
    val listenedSongs: Int? = null,
    val dbSizeBytes: Long? = null,
    /** the active profile's settings file size, null when absent/empty or the read failed. */
    val settingsSizeBytes: Long? = null,
    /** current/max bytes, null when the reading failed. */
    val imagesCache: Pair<Long, Long>? = null,
    /** current/max bytes, null when the reading failed. */
    val downloadsCache: Pair<Long, Long>? = null,
    /** true when the configured download cache size is Disabled (the row shows "Turn off"). */
    val downloadsCacheDisabled: Boolean = false,
    val downloadsPaused: Boolean = false,
    /** the scheduled jobs, null when the WorkManager read failed (the jobs row shows "No data"). */
    val jobs: List<JobSnapshot>? = null,
    val backupInterval: Int = BackupManager.INTERVAL_NONE,
    val backupJob: JobSnapshot? = null,
    val mbRateLimitedSeconds: Long = 0L,
    val ytSession: MainApplication.CookieStatus = MainApplication.CookieStatus.NOT_LOGGED_IN,
    val listenTogether: ListenTogetherSnapshot? = null,
    /** true when a Discord RPC personal access token is configured (encrypted preferences). */
    val discordTokenConfigured: Boolean = false,
    val batteryOptimizationsIgnored: Boolean = false,
    /** (timestamp line, first stacktrace line) of the last crash block, null when none. */
    val lastCrash: Pair<String, String>? = null,
    /** the number of complete crash blocks in the log file (0 = no crash ever recorded). */
    val crashCount: Int = 0,
    val debugLogsEnabled: Boolean = false,
    /** true when debug is enabled and the log file exists with content (Export is available). */
    val debugLogFileAvailable: Boolean = false,
    val lastfmSessionAvailable: Boolean = false,
)

/**
 * Loads [MaintenanceSnapshot] on the DATA dispatcher. Memory reads are direct; every disk
 * I/O chunk is individually guarded so one failure only blanks its own row.
 */
@OptIn(UnstableApi::class)
internal suspend fun loadMaintenanceSnapshot(context: Context): MaintenanceSnapshot {
    return withContext(NzikDispatchers.DATA) {
        val app = context.applicationContext
        val preferences = app.preferences

        val dedup = runCatching { MaintenanceStateStore.readDedup(app) }.getOrNull()
        val convergence = runCatching { MaintenanceStateStore.readConvergence(app) }.getOrNull()
        val dbCleanup = runCatching { MaintenanceStateStore.readDbCleanup(app) }.getOrNull()
        val downloadRevalidation = runCatching { MaintenanceStateStore.readDownloadRevalidation(app) }.getOrNull()
        val downloadSelfHeal = runCatching { MaintenanceStateStore.readDownloadSelfHeal(app) }.getOrNull()

        val lastSyncTime = runCatching { getLastSyncTime() }.getOrDefault(0L)

        // Library: the 4 COUNT(*) DAO queries + the listened-songs count + the DB file size
        val libraryCounts = runCatching {
            intArrayOf(
                Database.songTable.countAll(),
                Database.artistTable.countAll(),
                Database.albumTable.countAll(),
                Database.playlistTable.countAll(),
            )
        }.getOrNull()
        val listenedSongs = runCatching { Database.eventTable.countListenedSongs() }.getOrNull()
        val dbSizeBytes = runCatching { app.getDatabasePath(Database.FILE_NAME).length() }.getOrNull()

        // Storage: images (coil, memory), downloads (media3 cache, memory)
        val activeProfileId = getActiveProfile(app)
        // The active profile's settings file (the profile sheet's Settings row source)
        val settingsSizeBytes =
            runCatching { profilePrefsFile(app, activeProfileId).length().takeIf { it > 0L } }.getOrNull()
        val imagesCache = runCatching {
            val max = configuredImageCacheBytes(preferences)
            // The ACTIVE profile's coil cache (tracked) + the other distinct coil dirs
            // (base + every profile, deduped — spec-profile-data-separation) walked.
            val activeCoilDir = coilImageCacheDir(app, activeProfileId)
            val activeCoil = ImageCacheFactory.getCacheSize()
            val otherCoil = allDataDirs(app) { coilImageCacheDir(app, it) }
                .filterNot { it.absolutePath == activeCoilDir.absolutePath }
                .sumOf { totalDirectorySize(it) }
            (activeCoil + otherCoil) to max
        }.getOrNull()
        val downloadLimit = runCatching {
            val owner = settingsProfileFor(app, activeProfileId, ProfileDataItem.DOWNLOADS)
            profileDataPrefs(app, owner).getEnum(
                exoPlayerDiskDownloadCacheMaxSizeKey,
                ExoPlayerDiskDownloadCacheMaxSize.`2GB`,
            )
        }.getOrNull()
        val downloadsCache = runCatching {
            val limit = downloadLimit ?: return@runCatching null
            // The ACTIVE profile's download cache (tracked) + the other distinct
            // download dirs (base + every profile, deduped — spec-profile-data-separation)
            // walked. Null active dir (a Disabled cache lives in a temp dir) is
            // excluded from the dedup, so it is never double-counted.
            val activeDownloadsDir = downloadsDir(app, activeProfileId)
            val activeDownloads = MyDownloadHelper.getDownloadCache(app).cacheSpace
            val otherDownloads = allDataDirs(app) { downloadsDir(app, it) }
                .filterNot { activeDownloadsDir != null && it.absolutePath == activeDownloadsDir.absolutePath }
                .sumOf { totalDirectorySize(it) }
            (activeDownloads + otherDownloads) to (limit.persistentMaxBytes ?: 0L)
        }.getOrNull()
        val downloadsPaused = runCatching {
            ProfileDownloadCommands.capture(app)?.isPaused(app) == true
        }.getOrDefault(false)

        // Scheduled jobs (one chunk feeding TWO rows: the jobs row and the backup row's
        // last-run state — WorkManager is disk-backed: await on the DATA dispatcher)
        val jobs = runCatching {
            val workManager = WorkManager.getInstance(app)
            val all = MAINTENANCE_JOB_NAMES.map { name ->
                val info = workManager.getWorkInfosForUniqueWork(name).await().firstOrNull()
                JobSnapshot(name, info?.state, info?.nextScheduleTimeMillis ?: 0L)
            }
            all to all.firstOrNull { it.name == "AutoBackupWorker" }
        }.getOrNull()

        val backupInterval =
            runCatching { preferences.getInt(BackupManager.PREF_INTERVAL, BackupManager.INTERVAL_NONE) }
                .getOrDefault(BackupManager.INTERVAL_NONE)

        val mbRateLimitedSeconds =
            runCatching { MBMetadataHelper.Default.circuitOpenRemainingSeconds() }.getOrDefault(0L)

        val ytSession = runCatching { MainApplication.cookieStatus }.getOrNull()
            ?: MainApplication.CookieStatus.NOT_LOGGED_IN

        val listenTogether = runCatching {
            val client = ListenTogetherClient.getInstance()
            if (client == null) {
                // LT_NEVER_STARTED (spec matrix): the client was never started in this
                // process — a distinct state from "disconnected", so it gets its own label
                ListenTogetherSnapshot(
                    stateResId = R.string.maintenance_lt_not_started,
                    roleResId = null,
                    roomCode = null,
                )
            } else {
                ListenTogetherSnapshot(
                    stateResId = when (client.connectionState.value) {
                        ConnectionState.DISCONNECTED -> R.string.maintenance_lt_disconnected
                        ConnectionState.CONNECTING -> R.string.maintenance_lt_connecting
                        ConnectionState.CONNECTED -> R.string.maintenance_lt_connected
                        ConnectionState.RECONNECTING -> R.string.maintenance_lt_reconnecting
                        ConnectionState.ERROR -> R.string.maintenance_lt_error
                    },
                    roleResId = when (client.role.value) {
                        RoomRole.HOST -> R.string.maintenance_lt_host
                        RoomRole.GUEST -> R.string.maintenance_lt_guest
                        RoomRole.NONE -> null
                    },
                    roomCode = client.roomState.value?.roomCode,
                )
            }
        }.getOrNull()

        val discordTokenConfigured = runCatching {
            app.encryptedPreferences.getString(discordPersonalAccessTokenKey, "")
                ?.isNotBlank() ?: false
        }.getOrDefault(false)

        val batteryOptimizationsIgnored =
            runCatching { app.isIgnoringBatteryOptimizations }.getOrDefault(false)

        // Last crash: read the log file once — the row shows the LAST complete block's
        // presence (not its content) plus the total number of complete crash blocks
        val crashLogContent = runCatching {
            File(profileDiagnosticsDir(app), "N-Zik_crash_log.txt")
                .takeIf { it.exists() && it.length() > 0 }
                ?.readText()
        }.getOrNull()
        val crashes = crashLogContent?.let(::crashSummary)

        val debugLogsEnabled =
            runCatching { preferences.getBoolean(logDebugEnabledKey, false) }.getOrDefault(false)
        // The log file is only created at startup when debug is enabled (Timber tree), so
        // an enabled-but-not-restarted app has debug ON but no exportable file yet
        val debugLogFileAvailable =
            runCatching {
                debugLogsEnabled && File(profileDiagnosticsDir(app), "N-Zik_log.txt")
                    .let { it.exists() && it.length() > 0L }
            }.getOrDefault(false)
        val lastfmSessionAvailable =
            runCatching { LastFmActions.isSessionAvailable() }.getOrDefault(false)

        MaintenanceSnapshot(
            dedup = dedup,
            convergence = convergence,
            dbCleanup = dbCleanup,
            downloadRevalidation = downloadRevalidation,
            downloadSelfHeal = downloadSelfHeal,
            lastSyncTime = lastSyncTime,
            libraryCounts = libraryCounts,
            listenedSongs = listenedSongs,
            dbSizeBytes = dbSizeBytes,
            settingsSizeBytes = settingsSizeBytes,
            imagesCache = imagesCache,
            downloadsCache = downloadsCache,
            downloadsCacheDisabled = downloadLimit == ExoPlayerDiskDownloadCacheMaxSize.Disabled,
            downloadsPaused = downloadsPaused,
            jobs = jobs?.first,
            backupInterval = backupInterval,
            backupJob = jobs?.second,
            mbRateLimitedSeconds = mbRateLimitedSeconds,
            ytSession = ytSession,
            listenTogether = listenTogether,
            discordTokenConfigured = discordTokenConfigured,
            batteryOptimizationsIgnored = batteryOptimizationsIgnored,
            lastCrash = crashes?.last,
            crashCount = crashes?.count ?: 0,
            debugLogsEnabled = debugLogsEnabled,
            debugLogFileAvailable = debugLogFileAvailable,
            lastfmSessionAvailable = lastfmSessionAvailable,
        )
    }
}
