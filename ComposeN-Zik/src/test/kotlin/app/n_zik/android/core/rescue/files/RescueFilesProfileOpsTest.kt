package app.n_zik.android.core.rescue.files

import java.io.File
import java.io.RandomAccessFile

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import app.n_zik.android.core.rescue.recovery.RescueSeparateProfileDataScenarios
import app.n_zik.android.core.rescue.recovery.deletionPurgesEveryOwnedNetworkCacheAndArtworkMetadataScenario
import app.n_zik.android.core.rescue.recovery.ignoresBaseProfileDeletion
import app.n_zik.android.core.rescue.recovery.ignoresEmptyProfileDeletion
import app.n_zik.android.core.rescue.recovery.preservesSurvivingActiveProfile
import app.n_zik.android.core.rescue.recovery.purgesProfileIdentityAndFiles
import app.n_zik.android.core.rescue.recovery.reportsGlassDeletionFailure
import app.n_zik.android.core.rescue.recovery.reportsGlassResetFailure
import app.n_zik.android.core.rescue.recovery.resetAndRestoreSwapOnlyTheSelectedProfilesPlaylistCoversScenario
import app.n_zik.android.core.rescue.recovery.resetBaseProfile
import app.n_zik.android.core.rescue.recovery.resetBaseWithoutExistingFiles
import app.n_zik.android.core.rescue.recovery.resetEmptySelection
import app.n_zik.android.core.rescue.recovery.resetNamedProfileAndKeepItsSlot
import app.n_zik.android.core.rescue.recovery.resetProfileDisplayName
import app.n_zik.android.core.rescue.recovery.resetPurgesEveryOwnedNetworkCacheAndArtworkMetadataWithoutRestoringThemScenario
import app.n_zik.android.core.rescue.recovery.returnsToBaseAfterActiveProfileDeletion
import app.n_zik.android.core.rescue.snapshot.ProfileResetSnapshot
import app.n_zik.android.core.rescue.snapshot.legacyProfileBackupCannotLeaveANewerGitHubIdentityOverRestoredCredentialsScenario
import app.n_zik.android.core.rescue.snapshot.olderVerifiedProfileSnapshotClearsTheNewerIdentityAndKeepsItForRollbackScenario
import app.n_zik.android.core.rescue.snapshot.profileRestoreSwapsGitHubIdentityAndCredentialsTogetherScenario
import app.n_zik.android.core.rescue.snapshot.resetProfilesBacksUpTheBaseBeforeWipingScenario
import app.n_zik.android.core.rescue.snapshot.resetProfilesBacksUpTheDataBeforeWipingScenario
import app.n_zik.android.core.rescue.snapshot.restoreProfilesBringsTheBaseBackScenario
import app.n_zik.android.core.rescue.snapshot.restoreProfilesBringsTheDataBackScenario
import app.n_zik.android.core.rescue.snapshot.restoreProfilesIsANoOpForAnEmptySelectionScenario
import app.n_zik.android.core.rescue.snapshot.restoreProfilesParksTheFreshDatabaseAsTheNewBackupScenario
import app.n_zik.android.core.rescue.snapshot.restoreProfilesSkipsTheIdsWithoutABackupScenario

/** Exercises Rescue Center profile operations against isolated on-disk files. */
class RescueFilesProfileOpsTest {

    private val scenarios
        get() = RescueSeparateProfileDataScenarios(context, store, filesDir, cacheDir, sharedPrefsDir, databasesDir, profileFiles)

    @TempDir
    lateinit var tmp: File

    internal lateinit var filesDir: File
        private set
    private lateinit var cacheDir: File
    internal lateinit var sharedPrefsDir: File
        private set
    internal lateinit var databasesDir: File
        private set
    private lateinit var profileFiles: RescueProfileFileFixtures
    internal lateinit var context: Context
        private set

    // The real profile_preferences store, backed by an in-memory map.
    internal val store = mutableMapOf<String, Any?>()

    // The fluent put chain hands the editor back; inside `answers { }` the receiver is
    // the MockKAnswerScope, so the mock is referenced by name, not `this`.
    private val editor = mockk<SharedPreferences.Editor>(relaxed = true)

    init {
        every { editor.putString(any(), any()) } answers {
            store[firstArg<String>()] = secondArg<String>()
            editor
        }
        every { editor.putLong(any(), any()) } answers {
            store[firstArg<String>()] = secondArg<Long>()
            editor
        }
        every { editor.remove(any()) } answers {
            store.remove(firstArg<String>())
            editor
        }
        every { editor.putBoolean(any(), any()) } answers {
            store[firstArg<String>()] = secondArg<Boolean>()
            editor
        }
    }

    @BeforeEach
    fun setup() {
        filesDir = File(tmp, "files").apply { mkdirs() }
        cacheDir = File(tmp, "cache").apply { mkdirs() }
        sharedPrefsDir = File(tmp, "shared_prefs").apply { mkdirs() }
        databasesDir = File(tmp, "databases").apply { mkdirs() }
        profileFiles = RescueProfileFileFixtures(filesDir, cacheDir, sharedPrefsDir, databasesDir)
        val prefs = mockk<SharedPreferences> {
            every { all } returns emptyMap()
            every { edit() } answers { editor }
            // Reads go through the same in-memory map the editor writes to.
            every { getString(any(), any()) } answers { store[firstArg<String>()] as String? }
            every { getLong(any(), any()) } answers { (store[firstArg<String>()] as? Long) ?: secondArg() }
            every { getBoolean(any(), any()) } answers { (store[firstArg<String>()] as? Boolean) ?: secondArg() }
        }
        context = mockk()
        every { context.applicationContext } returns context
        every { editor.commit() } returns true
        every { context.filesDir } returns filesDir
        // The profile data resolver reads the profile's OWN store (preferences_<id>) for its
        // location setting, so every store name resolves to the same mock.
        every { context.getSharedPreferences(any(), any()) } returns prefs
        // The location default (System) puts the caches under the cache dir.
        every { context.cacheDir } returns cacheDir
        // deleteSharedPreferences removes the shared_prefs XML of the name (API 24+).
        every { context.deleteSharedPreferences(any()) } answers {
            val name = firstArg<String>()
            val xml = File(sharedPrefsDir, "$name.xml")
            val xmlBak = File(sharedPrefsDir, "$name.xml.bak")
            if (xml.exists()) xml.delete()
            if (xmlBak.exists()) xmlBak.delete()
            !xml.exists() && !xmlBak.exists()
        }
        // The database files live in the fake databases dir, exactly like getDatabasePath
        // would resolve them.
        every { context.deleteDatabase(any()) } answers {
            File(databasesDir, firstArg<String>()).let { if (it.exists()) it.delete() else true }
        }
        every { context.getDatabasePath(any()) } answers {
            File(databasesDir, firstArg<String>())
        }
        // The public entry points (clearCache / deleteDownloads) probe the external
        // cache dir too — the unit test runs with none.
        every { context.externalCacheDir } returns null
        every { context.externalCacheDirs } returns emptyArray()
        // The profile backup/restore reads the settings XMLs from the data dir
        // (the plain shared_prefs dir — the profile suffix lives in the file name).

        // dataDir is a Java field, not a method: mockk cannot stub it, so it is set
        // reflectively on the proxy (the stub class carries the field).
        val appInfo = mockk<ApplicationInfo>()
        ApplicationInfo::class.java.getDeclaredField("dataDir").apply {
            isAccessible = true
            set(appInfo, tmp.absolutePath)
        }
        every { context.applicationInfo } returns appInfo
        // Production contract: the screen initializes the rescue target before any
        // file operation (the first call wins — the rest are no-ops).
        RescueFiles.initialize(context)
    }

    internal fun seedProfileFiles(profile: String, db: String, prefs: Boolean = true) =
        profileFiles.seedProfileFiles(profile, db, prefs)

    internal fun seedBaseFiles() = profileFiles.seedBaseFiles()

    @Test
    fun `rescue database, profile and settings mutations are rejected while main holds the lease`() {
        seedBaseFiles()
        seedProfileFiles("work", "data_work.db")
        val backup = File(filesDir, "rescue_backups/data.db").apply {
            parentFile?.mkdirs()
            writeText("backup")
        }
        val mutations: List<() -> Result<*>> = listOf(
            { RescueFiles.resetDatabase(context) },
            { RescueFiles.restoreDatabase(context) },
            { RescueFiles.deleteProfiles(context, listOf("work")) },
            { RescueFiles.resetProfiles(context, listOf("work")) },
            { RescueFiles.restoreProfiles(context, listOf("work")) },
            { RescueFiles.deleteBackups(context) },
            { RescueFiles.resetSettings(context) },
            { RescueFiles.restoreSettings(context) },
            { RescueFiles.clearCache(context) },
            { RescueFiles.deleteDownloads(context) },
        )

        RandomAccessFile(filesDir.resolve("database-main.lock"), "rw").use { handle ->
            handle.channel.lock().use {
                for (mutation in mutations) {
                    assertEquals("The main process is using the database", mutation().exceptionOrNull()?.message)
                }
            }
        }

        assertEquals("db", File(databasesDir, "data.db").readText())
        assertEquals("db", File(databasesDir, "data_work.db").readText())
        assertEquals("backup", backup.readText())
    }

    // The per-profile DATA dirs (spec-profile-data-separation): the location default
    // (System) puts the caches under the cache dir, covers + waveforms always under

    // filesDir, the index in the databases dir.

    private fun seedSeparateData(
        profile: String,
        downloads: Boolean = true,
        mediaCache: Boolean = true,
        images: Boolean = true,
        waveforms: Boolean = true,
        index: Boolean = true,
        streamingFileName: String = "stream.bin",
    ) = profileFiles.seedSeparateData(profile, downloads, mediaCache, images, waveforms, index, streamingFileName)

    private fun seedBaseData(streamingFileName: String = "stream.bin") = profileFiles.seedBaseData(streamingFileName)

    // deleteProfiles

    @Test
    fun interruptedDeletionIsReplayedBeforeAProfileIdCanBeReused() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")
        val marker = filesDir.resolve("profile-deletions/work").apply {
            parentFile?.mkdirs()
            createNewFile()
        }

        RescueFiles.resumeProfileDeletions(context)

        assertFalse(marker.exists())
        assertFalse(File(databasesDir, "data_work.db").exists())
        assertFalse(File(sharedPrefsDir, "preferences_work.xml").exists())
        assertTrue(File(filesDir, "Profiles_names.txt").readText().isBlank())
    }

    @Test
    fun snapshotCanRestoreWhileNewlyPrivateCategoriesStayIntact() {
        val live = filesDir.resolve("library").apply { writeText("saved library") }
        val snapshot = ProfileResetSnapshot(filesDir.resolve("snapshots/principal"))
        snapshot.reset(mapOf("library" to live), { "" }) {}
        val waveforms = filesDir.resolve("waveforms").apply { writeText("newly private waveforms") }

        snapshot.restore(mapOf("library" to live, "waveforms" to waveforms), { "" }) {}

        assertEquals("saved library", live.readText())
        assertEquals("newly private waveforms", waveforms.readText())
    }

    @Test
    fun deleteProfilesPurgesNamesSettingsDatabaseAndFace() = purgesProfileIdentityAndFiles()

    @Test
    fun deleteProfilesReportsGlassDeletionFailure() = reportsGlassDeletionFailure()

    @Test
    fun resetProfilesReportsGlassDeletionFailure() = reportsGlassResetFailure()

    @Test
    fun deleteProfilesSwitchesTheActiveProfileToTheBaseWhenItIsDeleted() = returnsToBaseAfterActiveProfileDeletion()

    @Test
    fun deleteProfilesKeepsTheActiveSlotWhenTheActiveProfileSurvives() = preservesSurvivingActiveProfile()

    @Test
    fun deleteProfilesIgnoresTheBaseId() = ignoresBaseProfileDeletion()

    @Test
    fun deleteProfilesIsANoOpForAnEmptySelection() = ignoresEmptyProfileDeletion()

    // resetProfiles — the base

    @Test
    fun resetProfilesResetsTheBaseLikeAnyOtherProfile() =
        resetBaseProfile()

    @Test
    fun resetProfilesOnTheBaseSucceedsOnAFreshInstallWithoutAnyBaseFiles() =
        resetBaseWithoutExistingFiles()

    @Test
    fun resetProfilesWipesTheDataButKeepsTheProfileInTheList() =
        resetNamedProfileAndKeepItsSlot()

    @Test
    fun resetProfilesClearsTheDisplayNamesAndMirrorsItInTheNamesFile() =
        resetProfileDisplayName()

    @Test
    fun resetProfilesIsANoOpForAnEmptySelection() =
        resetEmptySelection()

    internal fun backupDir(profile: String) = profileFiles.backupDir(profile)

    private fun seedRegenerableCaches() = profileFiles.seedRegenerableCaches(tmp, context)

    @Test
    fun resetPurgesEveryOwnedNetworkCacheAndArtworkMetadataWithoutRestoringThem() =
        resetPurgesEveryOwnedNetworkCacheAndArtworkMetadataWithoutRestoringThemScenario(::seedRegenerableCaches)

    @Test
    fun deletionPurgesEveryOwnedNetworkCacheAndArtworkMetadata() =
        deletionPurgesEveryOwnedNetworkCacheAndArtworkMetadataScenario(::seedRegenerableCaches)

    @Test
    fun resetAndRestoreSwapOnlyTheSelectedProfilesPlaylistCovers() =
        resetAndRestoreSwapOnlyTheSelectedProfilesPlaylistCoversScenario()

    @Test
    fun resetProfilesBacksUpTheDataBeforeWiping() =
        resetProfilesBacksUpTheDataBeforeWipingScenario()

    @Test
    fun restoreProfilesBringsTheDataBack() =
        restoreProfilesBringsTheDataBackScenario()

    @Test
    fun profileRestoreSwapsGitHubIdentityAndCredentialsTogether() =
        profileRestoreSwapsGitHubIdentityAndCredentialsTogetherScenario()

    @Test
    fun olderVerifiedProfileSnapshotClearsTheNewerIdentityAndKeepsItForRollback() =
        olderVerifiedProfileSnapshotClearsTheNewerIdentityAndKeepsItForRollbackScenario()

    @Test
    fun legacyProfileBackupCannotLeaveANewerGitHubIdentityOverRestoredCredentials() =
        legacyProfileBackupCannotLeaveANewerGitHubIdentityOverRestoredCredentialsScenario()

    @Test
    fun restoreProfilesParksTheFreshDatabaseAsTheNewBackup() =
        restoreProfilesParksTheFreshDatabaseAsTheNewBackupScenario()

    @Test
    fun restoreProfilesSkipsTheIdsWithoutABackup() =
        restoreProfilesSkipsTheIdsWithoutABackupScenario()

    @Test
    fun restoreProfilesIsANoOpForAnEmptySelection() =
        restoreProfilesIsANoOpForAnEmptySelectionScenario()

    @Test
    fun resetProfilesBacksUpTheBaseBeforeWiping() =
        resetProfilesBacksUpTheBaseBeforeWipingScenario()

    @Test
    fun restoreProfilesBringsTheBaseBack() =
        restoreProfilesBringsTheBaseBackScenario()

    // Per-profile data (spec-profile-data-separation: the SEPARATE data is
    // wiped/backup'd with the profile, the SHARED items are never touched)

    @Test
    fun deleteProfileDataFilesWipesTheSeparateDataAndKeepsTheBase() = scenarios.deleteProfileDataFilesWipesTheSeparateDataAndKeepsTheBase()

    @Test
    fun deleteProfileDataFilesNeverTouchesTheSharedItems() = scenarios.deleteProfileDataFilesNeverTouchesTheSharedItems()

    @Test
    fun deleteProfileDataFilesIsANoOpForTheBase() = scenarios.deleteProfileDataFilesIsANoOpForTheBase()

    @Test
    fun deleteProfileDataFilesWipesStaleSeparateDirsEvenWhenTheItemsAreSharedNow() = scenarios.deleteProfileDataFilesWipesStaleSeparateDirsEvenWhenTheItemsAreSharedNow()

    @Test
    fun deleteProfilesPurgesTheSeparateDataAndForgetsTheShareFlags() = scenarios.deleteProfilesPurgesTheSeparateDataAndForgetsTheShareFlags()

    @Test
    fun resetProfilesBacksUpPrivateCacheBeforeWiping() = scenarios.resetProfilesBacksUpPrivateCacheBeforeWiping()

    @Test
    fun resetProfilesNeverBacksUpTheSharedItems() = scenarios.resetProfilesNeverBacksUpTheSharedItems()

    @Test
    fun restoreProfilesBringsTheSeparateDataBackAndParksTheFreshOne() = scenarios.restoreProfilesBringsTheSeparateDataBackAndParksTheFreshOne()

    @Test
    fun restoreProfilesRestoresPrivateFilesWithoutReplacingTheSharedSource() = scenarios.restoreProfilesRestoresPrivateFilesWithoutReplacingTheSharedSource()

    @Test
    fun resetResumeKeepsBothDownloadRootsAndInactivePrivateCoversRestorable() = scenarios.resetResumeKeepsBothDownloadRootsAndInactivePrivateCoversRestorable()

    // Public entry points: the global cache clear / downloads delete must cover
    // the base AND every user profile's own suffixed data

    // (spec-profile-data-separation) — the private enumerators exercised through
    // the public [RescueFiles.clearCache] / [RescueFiles.deleteDownloads].

    @Test
    fun clearCacheCoversTheBaseAndEveryProfilesSeparateCaches() {
        File(filesDir, "Profiles_names.txt").writeText("work\nhome\n")
        val span = "1.0.123.v3.exo"
        seedBaseData(streamingFileName = span)
        seedSeparateData("work", streamingFileName = span)
        seedSeparateData("home", streamingFileName = span)

        val result = RescueFiles.clearCache(context)

        assertTrue(result.isSuccess)
        // The base streaming + image caches are cleared
        assertFalse(File(cacheDir, "exoplayer").exists())
        assertFalse(File(cacheDir, "coil").exists())
        // Every profile's own suffixed streaming + image caches are cleared too
        assertFalse(File(cacheDir, "exoplayer_work").exists())
        assertFalse(File(cacheDir, "coil_work").exists())
        assertFalse(File(cacheDir, "exoplayer_home").exists())
        assertFalse(File(cacheDir, "coil_home").exists())
        // The downloads (base + every profile) survive a cache clear
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        assertTrue(File(cacheDir, "exo_downloads_work/dl.bin").exists())
        assertTrue(File(cacheDir, "exo_downloads_home/dl.bin").exists())
        // Covers + waveforms (filesDir) survive a cache clear
        assertTrue(File(filesDir, "app_covers/cover.jpg").exists())
        assertTrue(File(filesDir, "app_covers_work/cover.jpg").exists())
        assertTrue(File(filesDir, "waveforms/x.json").exists())
        assertTrue(File(filesDir, "waveforms_work/x.json").exists())
        // The index databases are never cleared
        assertTrue(File(databasesDir, "exoplayer_internal.db").exists())
        assertTrue(File(databasesDir, "exoplayer_internal_work.db").exists())
    }

    @Test
    fun deleteDownloadsRefusesAnUnverifiedIndexWithoutWipingMedia() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedBaseData()
        seedSeparateData("work")

        assertTrue(RescueFiles.deleteDownloads(context).isFailure)
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").isFile)
        assertTrue(File(cacheDir, "exo_downloads_work/dl.bin").isFile)
        assertTrue(File(databasesDir, "exoplayer_internal.db").isFile)
        assertTrue(File(databasesDir, "exoplayer_internal_work.db").isFile)
        assertTrue(File(cacheDir, "exoplayer/stream.bin").isFile)
    }

    @Test
    fun deleteBackupsPreservesTheSnapshotDuringAnInterruptedReset() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")
        every { context.deleteSharedPreferences("nzik_square_glass_v2_work") } returns false

        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isFailure)
        assertTrue(RescueFiles.deleteBackups(context).isFailure)
        assertEquals("db", File(backupDir("work"), "data_work.db").readText())
        assertTrue(File(backupDir("work"), ".reset-pending").isFile)
    }
}
