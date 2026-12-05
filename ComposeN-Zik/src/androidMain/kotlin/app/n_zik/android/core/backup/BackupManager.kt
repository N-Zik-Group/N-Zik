package app.n_zik.android.core.backup

import java.io.File
import java.time.LocalDateTime
import java.time.Year
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.BuildConfig
import app.n_zik.android.components.dialog.backup.BackupContent
import app.n_zik.android.components.settings.appearance.preview.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.ThemeStoreLibrary
import app.n_zik.android.components.settings.appearance.preview.themeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.writeThemeCollectionArchive
import app.n_zik.android.core.network.fullOfflineModeKey
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.profiles.profileDataPrefs
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.isProfileIdSafe

object BackupManager {
    const val PREF_INTERVAL = "autoBackupIntervalKey"
    const val PREF_DB_CHANGE = "autoBackupOnDbChangeKey"
    const val PREF_URI = "autoBackupUriKey"
    const val PREF_MAX_BACKUPS = "autoBackupMaxBackupsKey"
    const val PREF_CUSTOM_INTERVAL_VALUE = "autoBackupCustomIntervalValueKey"
    const val PREF_CUSTOM_INTERVAL_UNIT = "autoBackupCustomIntervalUnitKey"
    const val PREF_SCHEDULE_HOUR = "autoBackupScheduleHourKey"
    const val PREF_SCHEDULE_DAY_OF_WEEK = "autoBackupScheduleDayOfWeekKey"
    const val PREF_SCHEDULE_DAY_OF_MONTH = "autoBackupScheduleDayOfMonthKey"
    const val PREF_ENABLED = "autoBackupEnabledKey"
    const val PREF_TARGET = "autoBackupTargetKey"
    const val PREF_INCLUDE_YTB = "autoBackupIncludeYtbKey"
    const val PREF_INCLUDE_DISCORD = "autoBackupIncludeDiscordKey"
    const val PREF_INCLUDE_LASTFM = "autoBackupIncludeLastfmKey"
    const val PREF_INCLUDE_GITHUB = "autoBackupIncludeGitHubKey"
    const val PREF_INCLUDE_PROXY = "autoBackupIncludeProxyKey"
    const val PREF_PRE_INSTALL = "autoBackupPreInstallKey"

    const val TARGET_DATABASE = 0
    const val TARGET_SETTINGS = 1
    const val TARGET_BOTH = 2
    const val TARGET_ACCOUNTS = 3
    const val TARGET_ALL = 4

    const val INTERVAL_NONE = 0
    const val INTERVAL_HOURLY = 1
    const val INTERVAL_DAILY = 2
    const val INTERVAL_WEEKLY = 3
    const val INTERVAL_CUSTOM = 4
    const val INTERVAL_MONTHLY = 5

    const val UNIT_MINUTES = 1
    const val UNIT_HOURS = 2
    const val UNIT_DAYS = 3
    const val UNIT_WEEKS = 4
    const val UNIT_MONTHS = 5

    private const val WORK_NAME = "AutoBackupWorker"
    private const val CHANGE_WORK_NAME = "AutoBackupOnDatabaseChange"
    private const val DATABASE_CHANGE = "backup_database_change"
    private val backupMutex = Mutex()

    internal fun isDatabaseChangeBackup(input: Data): Boolean = input.getBoolean(DATABASE_CHANGE, false)

    private fun cancelDatabaseChangeBackup(workManager: WorkManager, owner: ProfileStorageIdentity) {
        workManager.cancelUniqueWork(ProfileWorkOwner.name(CHANGE_WORK_NAME, owner))
    }

    internal fun calendarPreferenceRange(key: String): IntRange? = when (key) {
        PREF_SCHEDULE_HOUR -> 0..23
        PREF_SCHEDULE_DAY_OF_WEEK -> 1..7
        PREF_SCHEDULE_DAY_OF_MONTH -> 1..31
        else -> null
    }

    internal fun isEnabled(preferences: SharedPreferences): Boolean {
        if (preferences.contains(PREF_ENABLED)) return preferences.getBoolean(PREF_ENABLED, false)
        // Legacy backups were implicitly enabled by a destination and an active trigger.
        return !preferences.getString(PREF_URI, null).isNullOrBlank() &&
            (preferences.getInt(PREF_INTERVAL, INTERVAL_NONE) != INTERVAL_NONE ||
                preferences.getBoolean(PREF_PRE_INSTALL, false))
    }

    fun scheduleBackup(context: Context, interval: Int) {
        val owner = ProfileWorkOwner.capture(context) ?: return
        scheduleBackup(context, interval, owner)
    }

    internal fun scheduleBackup(context: Context, interval: Int, owner: ProfileStorageIdentity) {
        if (!ProfileWorkOwner.exists(context, owner)) return
        Timber.tag("AutoBackup").d("scheduleBackup called with interval: $interval")
        val workManager = WorkManager.getInstance(context)
        val workName = ProfileWorkOwner.name(WORK_NAME, owner)
        workManager.cancelUniqueWork(WORK_NAME)
        val prefs = profileDataPrefs(context, owner.id)
        if (interval == INTERVAL_NONE || !isEnabled(prefs) || prefs.getString(PREF_URI, "").isNullOrBlank()) {
            workManager.cancelUniqueWork(workName)
            cancelDatabaseChangeBackup(workManager, owner)
            return
        }

        val now = LocalDateTime.now()
        var targetTime = now
        val settings = prefs.all
        fun calendarPreference(key: String, defaultValue: Int): Int =
            (settings[key] as? Int)?.takeIf { it in checkNotNull(calendarPreferenceRange(key)) } ?: defaultValue

        when (interval) {
            INTERVAL_HOURLY -> {
                targetTime = now.plusHours(1)
            }
            INTERVAL_CUSTOM -> {
                val value = prefs.getInt(PREF_CUSTOM_INTERVAL_VALUE, 12).toLong()
                val unit = prefs.getInt(PREF_CUSTOM_INTERVAL_UNIT, UNIT_HOURS)
                targetTime = when (unit) {
                    UNIT_MINUTES -> now.plusMinutes(value)
                    UNIT_HOURS -> now.plusHours(value)
                    UNIT_DAYS -> now.plusDays(value)
                    UNIT_WEEKS -> now.plusWeeks(value)
                    UNIT_MONTHS -> now.plusMonths(value)
                    else -> now.plusHours(value)
                }
            }
            INTERVAL_DAILY -> {
                val hour = calendarPreference(PREF_SCHEDULE_HOUR, 2)
                targetTime = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
                if (!targetTime.isAfter(now)) {
                    targetTime = targetTime.plusDays(1)
                }
            }
            INTERVAL_WEEKLY -> {
                val hour = calendarPreference(PREF_SCHEDULE_HOUR, 2)
                val dayOfWeek = calendarPreference(PREF_SCHEDULE_DAY_OF_WEEK, 1)
                targetTime = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
                val daysUntilTarget = (dayOfWeek - targetTime.dayOfWeek.value + 7) % 7
                targetTime = targetTime.plusDays(daysUntilTarget.toLong())
                if (!targetTime.isAfter(now)) targetTime = targetTime.plusWeeks(1)
            }
            INTERVAL_MONTHLY -> {
                val hour = calendarPreference(PREF_SCHEDULE_HOUR, 2)
                val dayOfMonth = calendarPreference(PREF_SCHEDULE_DAY_OF_MONTH, 1)
                targetTime = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)

                val maxDays = targetTime.month.length(Year.isLeap(targetTime.year.toLong()))
                targetTime = targetTime.withDayOfMonth(minOf(dayOfMonth, maxDays))

                if (!targetTime.isAfter(now)) {
                    targetTime = targetTime.plusMonths(1)
                    val nextMaxDays = targetTime.month.length(Year.isLeap(targetTime.year.toLong()))
                    targetTime = targetTime.withDayOfMonth(minOf(dayOfMonth, nextMaxDays))
                }
            }
        }

        val initialDelay = ChronoUnit.MILLIS.between(now, targetTime)
        Timber.tag("AutoBackup").d("scheduleBackup: Enqueuing work with delay $initialDelay ms (Target time: $targetTime)")

        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(ProfileWorkOwner.input(owner))
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .build()

        workManager.enqueueUniqueWork(
            workName,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun triggerOnChangeBackup(context: Context) {
        val owner = ProfileWorkOwner.capture(context) ?: return
        if (!ProfileWorkOwner.isBound(context, owner)) return
        val prefs = profileDataPrefs(context, owner.id)
        val interval = prefs.getInt(PREF_INTERVAL, INTERVAL_NONE)
        if (interval == INTERVAL_NONE) return

        if (!isEnabled(prefs) || !prefs.getBoolean(PREF_DB_CHANGE, false) ||
            prefs.getString(PREF_URI, "").isNullOrBlank()
        ) return

        val input = Data.Builder().putAll(ProfileWorkOwner.input(owner)).putBoolean(DATABASE_CHANGE, true).build()
        val request = OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInputData(input)
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()

        // Coalesce bursts without pushing the deadline back or replacing a running backup.
        WorkManager.getInstance(context).enqueueUniqueWork(
            ProfileWorkOwner.name(CHANGE_WORK_NAME, owner),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    suspend fun executePreInstallBackup(context: Context): Boolean {
        val owner = ProfileWorkOwner.capture(context) ?: return false
        if (!ProfileWorkOwner.isBound(context, owner)) return false
        val prefs = profileDataPrefs(context, owner.id)
        val enabled = isEnabled(prefs) && prefs.getBoolean(PREF_PRE_INSTALL, false)
        if (!enabled) return true

        val uriString = prefs.getString(PREF_URI, "") ?: ""
        if (uriString.isEmpty()) {
            Timber.tag("AutoBackup").w("Pre-install backup: no URI configured")
            return false
        }

        Timber.tag("AutoBackup").i("Pre-install backup triggered")
        return executeBackup(context, uriString, owner)
    }

    suspend fun executeBackup(context: Context, uriString: String): Boolean =
        ProfileWorkOwner.capture(context)?.let { executeBackup(context, uriString, it) } ?: false

    internal suspend fun executeBackup(context: Context, uriString: String, owner: ProfileStorageIdentity): Boolean =
        backupMutex.withLock { executeOwnedBackup(context, uriString, owner) }

    private suspend fun executeOwnedBackup(context: Context, uriString: String, owner: ProfileStorageIdentity): Boolean {
        if (!ProfileWorkOwner.exists(context, owner)) return false
        Timber.tag("AutoBackup").i("Starting executeBackup to URI: $uriString")
        if (uriString.isEmpty()) return false
        val treeUri = Uri.parse(uriString)

        return withContext(NzikDispatchers.DATA) {
            val outputs = mutableListOf<OwnedAutoBackupRetention.Output>()
            try {
                val prefs = profileDataPrefs(context, owner.id)
                val target = prefs.getInt(PREF_TARGET, TARGET_DATABASE)
                val includeYtb = prefs.getBoolean(PREF_INCLUDE_YTB, false)
                val includeDiscord = prefs.getBoolean(PREF_INCLUDE_DISCORD, false)
                val includeLastfm = prefs.getBoolean(PREF_INCLUDE_LASTFM, false)
                val includeGitHub = prefs.getBoolean(PREF_INCLUDE_GITHUB, false)
                val includeProxy = prefs.getBoolean(PREF_INCLUDE_PROXY, false)
                Timber.tag("AutoBackup").d("executeBackup settings: Target=$target, IncludeYtb=$includeYtb, IncludeDiscord=$includeDiscord, IncludeLastfm=$includeLastfm, IncludeProxy=$includeProxy")

                var success = true
                val date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss"))
                // Keep the owner identifiable when a backup is imported later.
                val profile = owner.id
                val parts = backupPartsOf(target)

                if (parts.database) {
                    Timber.tag("AutoBackup").d("Starting database backup...")
                    val prepared = synchronized(DatabaseBackup) {
                        DatabaseRestoreJournal.withProfileStorageMutation(context) {
                            check(ProfileWorkOwner.exists(context, owner))
                            DatabaseBackup.prepareExport(context, profile)
                        }
                    }
                    prepared.use { export ->
                        ensureActive()
                        val fileName = autoBackupFileName(
                            BuildConfig.APP_NAME, profile, date, AutoBackupKind.DATABASE, export.format.extension
                        )
                        val newDocUri = writeBackupDocument(context, treeUri, export.format.mime, fileName) {
                            export.writeTo(context, it)
                        }
                        if (newDocUri == null) {
                            Timber.tag("AutoBackup").e("Failed to create document for database backup")
                            success = false
                        } else {
                            outputs += OwnedAutoBackupRetention.Output(newDocUri, AutoBackupKind.DATABASE)
                            Timber.tag("AutoBackup").i("Database backup successful to $fileName")
                        }
                    }
                }

                if (parts.settings) {
                    ensureActive()
                    check(ProfileWorkOwner.exists(context, owner))
                    Timber.tag("AutoBackup").d("Starting settings backup...")
                    val fileName = autoBackupFileName(BuildConfig.APP_NAME, profile, date, AutoBackupKind.SETTINGS)
                    val newDocUri = writeBackupDocument(context, treeUri, "text/csv", fileName) {
                        exportSettings(context, it, owner, includeYtb, includeDiscord, includeLastfm, includeProxy, includeGitHub)
                    }
                    if (newDocUri != null) {
                        outputs += OwnedAutoBackupRetention.Output(newDocUri, AutoBackupKind.SETTINGS)
                        Timber.tag("AutoBackup").i("Settings backup successful to $fileName")
                    } else {
                        Timber.tag("AutoBackup").e("Failed to create document for settings backup")
                        success = false
                    }

                }

                if (parts.themes) {
                    ensureActive()
                    val themes = ThemeStoreLibrary(prefs).downloads().filter {
                        it.theme != null && it.theme.themeId != BundledThemeId
                    }
                    if (themes.isNotEmpty()) {
                        val staged = File.createTempFile("theme-autobackup-", ".zip", context.cacheDir)
                        try {
                            val offline = prefs.getBoolean(fullOfflineModeKey, false)
                            staged.outputStream().use {
                                writeThemeCollectionArchive(context, it, themes, themeStoreCatalog(context, offline), !offline)
                            }
                            check(ProfileWorkOwner.exists(context, owner))
                            ensureActive()
                            val name = autoBackupFileName(BuildConfig.APP_NAME, profile, date, AutoBackupKind.THEMES)
                            val document = writeBackupDocument(context, treeUri, "application/zip", name) { uri ->
                                checkNotNull(context.contentResolver.openOutputStream(uri)).use { output ->
                                    staged.inputStream().use { it.copyTo(output) }
                                }
                            }
                            if (document == null) success = false
                            else outputs += OwnedAutoBackupRetention.Output(document, AutoBackupKind.THEMES)
                        } finally {
                            staged.delete()
                        }
                    }
                }

                if (parts.profileState) {
                    ensureActive()
                    // A fresh install can lack profile state without failing the backup.
                    Timber.tag("AutoBackup").d("Starting profile state backup...")
                    check(ProfileWorkOwner.exists(context, owner))
                    if (ProfileStateArchive.hasState(context)) {
                        val document = backupProfileState(context, treeUri, profile, date)
                        if (document == null) success = false
                        else outputs += OwnedAutoBackupRetention.Output(document, AutoBackupKind.PROFILE_STATE)
                    }
                }

                ensureActive()
                success = success && ProfileWorkOwner.exists(context, owner)
                recordBackupOutputs(context, owner, treeUri, outputs, if (success) prefs.getInt(PREF_MAX_BACKUPS, 5) else -1)
                Timber.tag("AutoBackup").i("executeBackup finished. Success: $success")
                success
            } catch (cancelled: CancellationException) {
                recordBackupOutputs(context, owner, treeUri, outputs, maximum = -1)
                throw cancelled
            } catch (e: Exception) {
                recordBackupOutputs(context, owner, treeUri, outputs, maximum = -1)
                Timber.tag("AutoBackup").e(e, "executeBackup failed with exception")
                false
            }
        }
    }

    suspend fun verifyBackupLocation(context: Context) {
        val owner = ProfileWorkOwner.capture(context) ?: return
        if (!ProfileWorkOwner.isBound(context, owner)) return
        val prefs = profileDataPrefs(context, owner.id)
        val workName = ProfileWorkOwner.name(WORK_NAME, owner)
        val uriString = prefs.getString(PREF_URI, "") ?: ""
        if (uriString.isEmpty()) return

        try {
            val treeUri = Uri.parse(uriString)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(
                treeUri, DocumentsContract.getTreeDocumentId(treeUri)
            )

            var exists = false
            try {
                val cursor = withContext(NzikDispatchers.DATA) {
                    context.contentResolver.query(
                        docUri,
                        arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                        null, null, null
                    )
                }
                cursor?.use {
                    if (it.moveToFirst()) exists = true
                }
            } catch (e: Exception) {
                exists = false
            }

            if (!exists) {
                Timber.tag("AutoBackup").w("Backup location is invalid or missing. Resetting PREF_URI.")
                prefs.edit().putString(PREF_URI, "").apply()
                prefs.edit().putInt(PREF_INTERVAL, INTERVAL_NONE).apply()
                val workManager = WorkManager.getInstance(context)
                workManager.cancelUniqueWork(workName)
                cancelDatabaseChangeBackup(workManager, owner)
            }
        } catch (e: Exception) {
            Timber.tag("AutoBackup").e(e, "Error verifying backup location")
            prefs.edit().putString(PREF_URI, "").apply()
            prefs.edit().putInt(PREF_INTERVAL, INTERVAL_NONE).apply()
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(workName)
            cancelDatabaseChangeBackup(workManager, owner)
        }
    }
}

/** Kind of an auto-backup file. The infix and the extension are part of the file name. */
internal enum class AutoBackupKind(val infix: String, val extension: String) {
    DATABASE("", "sqlite"),
    SETTINGS("_Settings", "csv"),
    PROFILE_STATE("_Profiles", "txt"),
    THEMES("_Themes", "zip");
}

/** Includes the profile ID so the owner can be recognized on import. */
internal fun autoBackupFileName(
    appName: String,
    profile: String,
    date: String,
    kind: AutoBackupKind,
    extension: String = kind.extension,
): String =
    "${appName}_${profile}_${date}${kind.infix}_AutoBackup.$extension"

private val databaseAutoBackupName = Regex(
    """${Regex.escape(BuildConfig.APP_NAME)}_(?:(.+)_)?\d{4}-\d{2}-\d{2}_\d{6}_AutoBackup(?: \(\d+\))?\.((?i:sqlite|db|zip))""",
)

/** Classifies generated backups, including legacy database, settings and profile-face names. */
internal fun autoBackupKindOf(displayName: String): AutoBackupKind? {
    if (!displayName.contains("AutoBackup")) return null
    return when {
        isDatabaseAutoBackup(displayName) -> AutoBackupKind.DATABASE
        displayName.endsWith("Settings_AutoBackup.csv") -> AutoBackupKind.SETTINGS
        displayName.endsWith("Themes_AutoBackup.zip") -> AutoBackupKind.THEMES
        displayName.endsWith("Profiles_AutoBackup.txt") -> AutoBackupKind.PROFILE_STATE
        displayName.endsWith("Face_AutoBackup.jpg") -> AutoBackupKind.PROFILE_STATE
        else -> null
    }
}

private fun isDatabaseAutoBackup(displayName: String): Boolean {
    val match = databaseAutoBackupName.matchEntire(displayName) ?: return false
    val profile = match.groupValues[1]
    return if (profile.isEmpty()) match.groupValues[2].equals("sqlite", ignoreCase = true) else isProfileIdSafe(profile)
}

/** Persist new checkbox selections above the range of the original radio values. */
private const val BackupSelectionMarker = 16

internal fun encodeAutoBackupSelection(selection: Int): Int {
    require(selection != 0 && selection and BackupContent.all == selection)
    return BackupSelectionMarker + selection
}

internal fun autoBackupSelection(target: Int): Int = when (target) {
    BackupManager.TARGET_SETTINGS -> BackupContent.Settings.flag
    BackupManager.TARGET_BOTH -> BackupContent.Database.flag or BackupContent.Settings.flag
    BackupManager.TARGET_ACCOUNTS -> BackupContent.Profiles.flag
    BackupManager.TARGET_ALL -> BackupContent.all xor BackupContent.Themes.flag
    in (BackupSelectionMarker + 1)..(BackupSelectionMarker + BackupContent.all) -> target - BackupSelectionMarker
    else -> BackupContent.Database.flag
}

internal data class BackupParts(
    val database: Boolean,
    val settings: Boolean,
    val profileState: Boolean,
    val themes: Boolean = false,
)

internal fun backupPartsOf(target: Int): BackupParts {
    val selection = autoBackupSelection(target)
    return BackupParts(
        database = BackupContent.Database.isSelected(selection),
        settings = BackupContent.Settings.isSelected(selection),
        profileState = BackupContent.Profiles.isSelected(selection),
        themes = BackupContent.Themes.isSelected(selection),
    )
}
