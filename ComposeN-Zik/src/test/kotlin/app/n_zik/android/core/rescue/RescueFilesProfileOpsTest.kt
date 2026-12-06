package app.n_zik.android.core.rescue

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import app.n_zik.android.core.profiles.invalidateProfileStorageIdentity
import app.n_zik.android.core.profiles.profileStorageGeneration
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.RandomAccessFile

/**
 * Tests the profile operations of the Rescue Center (spec-profiles-page-face, danger zone):
 * [RescueFiles.deleteProfiles] purges the chosen user profiles (names line, settings files,
 * database + WAL/SHM/journal, face entries, face files) and re-points the active slot to
 * the base when the active profile is deleted; [RescueFiles.resetProfiles] factory-freshes
 * the selected profiles — the base included (its database, settings files, face entries
 * and face files) — without touching the profile list or the active slot; and
 * [RescueFiles.restoreProfiles] brings the backed-up data back. The context is a fresh
 * mock — the operations run in the `:rescue` process where no live database exists, so
 * plain file operations are the whole surface.
 */
class RescueFilesProfileOpsTest {

    @TempDir
    lateinit var tmp: File

    private lateinit var filesDir: File
    private lateinit var cacheDir: File
    private lateinit var sharedPrefsDir: File
    private lateinit var databasesDir: File
    private lateinit var context: Context

    // The real profile_preferences store, backed by an in-memory map.
    private val store = mutableMapOf<String, Any?>()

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

    private fun seedProfileFiles(profile: String, db: String, prefs: Boolean = true) {
        if (prefs) {
            File(sharedPrefsDir, "preferences_$profile.xml").writeText("<xml/>")
            File(sharedPrefsDir, "secure_preferences_$profile.xml").writeText("<xml/>")
        }
        File(databasesDir, db).writeText("db")
        File(databasesDir, "$db-wal").writeText("wal")
        File(databasesDir, "$db-shm").writeText("shm")
        File(filesDir, "profiles/$profile/avatar.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1))
        }
    }

    private fun seedBaseFiles() {
        File(sharedPrefsDir, "preferences.xml").writeText("<xml/>")
        File(sharedPrefsDir, "secure_preferences.xml").writeText("<xml/>")
        File(databasesDir, "data.db").writeText("db")
        File(databasesDir, "data.db-wal").writeText("wal")
        File(databasesDir, "data.db-journal").writeText("journal")
        File(filesDir, "profiles/default/avatar.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1))
        }
    }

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

    private fun File.dirWithFile(name: String): File = apply {
        mkdirs()
        File(this, name).writeText("x")
    }

    /** The SEPARATE (suffixed) data of [profile], per item (images = coil + covers). */
    private fun seedSeparateData(
        profile: String,
        downloads: Boolean = true,
        mediaCache: Boolean = true,
        images: Boolean = true,
        waveforms: Boolean = true,
        index: Boolean = true,
        streamingFileName: String = "stream.bin",
    ) {
        if (downloads) File(cacheDir, "exo_downloads_$profile").dirWithFile("dl.bin")
        if (mediaCache) File(cacheDir, "exoplayer_$profile").dirWithFile(streamingFileName)
        if (images) {
            File(cacheDir, "coil_$profile").dirWithFile("img.bin")
            File(filesDir, "app_covers_$profile").dirWithFile("cover.jpg")
        }
        if (waveforms) File(filesDir, "waveforms_$profile").dirWithFile("x.json")
        if (index) {
            File(databasesDir, "exoplayer_internal_$profile.db").writeText("index")
            File(databasesDir, "exoplayer_internal_$profile.db-wal").writeText("wal")
        }
    }

    /** The base (unsuffixed) data — the shared locations every shared item maps onto. */
    private fun seedBaseData(streamingFileName: String = "stream.bin") {
        File(cacheDir, "exo_downloads").dirWithFile("dl.bin")
        File(cacheDir, "exoplayer").dirWithFile(streamingFileName)
        File(cacheDir, "coil").dirWithFile("img.bin")
        File(filesDir, "app_covers").dirWithFile("cover.jpg")
        File(filesDir, "waveforms").dirWithFile("x.json")
        File(databasesDir, "exoplayer_internal.db").writeText("base-index")
    }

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
    fun deleteProfilesPurgesNamesSettingsDatabaseAndFace() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\nhome\n")
        store["displayName_work"] = "Boulot"
        store["lastUsed_work"] = 123L
        store["displayName_home"] = "Home"
        seedProfileFiles("work", "data_work.db")
        seedProfileFiles("home", "data_home.db")

        val result = RescueFiles.deleteProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // The names file keeps only the surviving profile — the file mirrors the
        // store, so home's renamed display name comes back on its line.
        assertEquals("home\tHome", File(filesDir, "Profiles_names.txt").readText().trim())
        // Every file of the deleted profile is gone
        assertFalse(File(sharedPrefsDir, "preferences_work.xml").exists())
        assertFalse(File(sharedPrefsDir, "secure_preferences_work.xml").exists())
        assertFalse(File(databasesDir, "data_work.db").exists())
        assertFalse(File(databasesDir, "data_work.db-wal").exists())
        assertFalse(File(databasesDir, "data_work.db-shm").exists())
        assertFalse(File(filesDir, "profiles/work").exists())
        // Its face entries are forgotten
        assertNull(store["displayName_work"])
        assertNull(store["lastUsed_work"])
        // The surviving profile is untouched (files, face entries and names line)
        assertTrue(File(sharedPrefsDir, "preferences_home.xml").exists())
        assertTrue(File(databasesDir, "data_home.db").exists())
        assertTrue(File(filesDir, "profiles/home/avatar.jpg").exists())
        assertEquals("Home", store["displayName_home"])
    }

    @Test
    fun deleteProfilesReportsGlassDeletionFailure() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")
        every { context.deleteSharedPreferences("nzik_square_glass_v2_work") } returns false

        val result = RescueFiles.deleteProfiles(context, listOf("work"))

        assertTrue(result.isFailure, "a failed Glass deletion must not report a successful purge")
        assertEquals("Could not delete Glass settings", result.exceptionOrNull()?.message)
    }

    @Test
    fun resetProfilesReportsGlassDeletionFailure() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")
        every { context.deleteSharedPreferences("nzik_square_glass_v2_work") } returns false

        val result = RescueFiles.resetProfiles(context, listOf("work"))

        assertTrue(result.isFailure, "a failed Glass deletion must not report a successful reset")
        assertEquals("Could not delete Glass settings", result.exceptionOrNull()?.message)
    }

    @Test
    fun deleteProfilesSwitchesTheActiveProfileToTheBaseWhenItIsDeleted() {
        File(filesDir, "Profiles_names.txt").writeText("work\nhome\n")
        store["activeProfile"] = "work"
        seedProfileFiles("work", "data_work.db")

        val result = RescueFiles.deleteProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // The next launch must start on a valid profile: the active slot is the base
        assertEquals("default", store["activeProfile"])
        // The other profiles survive
        assertEquals("home", File(filesDir, "Profiles_names.txt").readText().trim())
    }

    @Test
    fun deleteProfilesKeepsTheActiveSlotWhenTheActiveProfileSurvives() {
        File(filesDir, "Profiles_names.txt").writeText("work\nhome\n")
        store["activeProfile"] = "work"
        seedProfileFiles("work", "data_work.db")
        seedProfileFiles("home", "data_home.db")

        val result = RescueFiles.deleteProfiles(context, listOf("home"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        assertEquals("work", store["activeProfile"], "the active profile survived: no switch")
        assertEquals("work", File(filesDir, "Profiles_names.txt").readText().trim())
    }

    @Test
    fun deleteProfilesIgnoresTheBaseId() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["activeProfile"] = "default"
        store["displayName_default"] = "Moi"
        store["lastUsed_default"] = 1L
        seedBaseFiles()
        seedProfileFiles("work", "data_work.db")

        val result = RescueFiles.deleteProfiles(context, listOf("default"))

        assertTrue(result.isSuccess)
        assertEquals(0, result.getOrNull(), "the base is never deleted by the profile deletion")
        // Nothing was touched
        assertTrue(File(databasesDir, "data.db").exists())
        assertTrue(File(sharedPrefsDir, "preferences.xml").exists())
        assertTrue(File(filesDir, "profiles/default/avatar.jpg").exists())
        assertEquals("Moi", store["displayName_default"])
        assertEquals("work", File(filesDir, "Profiles_names.txt").readText().trim())
        assertEquals("default", store["activeProfile"])
    }

    @Test
    fun deleteProfilesIsANoOpForAnEmptySelection() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")

        val result = RescueFiles.deleteProfiles(context, emptyList())

        assertTrue(result.isSuccess)
        assertEquals(0, result.getOrNull())
        assertEquals("work", File(filesDir, "Profiles_names.txt").readText().trim())
        assertTrue(File(databasesDir, "data_work.db").exists())
    }

    // resetProfiles — the base

    @Test
    fun resetProfilesResetsTheBaseLikeAnyOtherProfile() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\n")
        store["activeProfile"] = "default"
        store["displayName_default"] = "Moi"
        store["lastUsed_default"] = 42L
        store["displayName_work"] = "Boulot"
        seedBaseFiles()
        seedProfileFiles("work", "data_work.db")

        val result = RescueFiles.resetProfiles(context, listOf("default"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // The base files are gone (database + WAL/journal, settings, face)
        assertFalse(File(databasesDir, "data.db").exists())
        assertFalse(File(databasesDir, "data.db-wal").exists())
        assertFalse(File(databasesDir, "data.db-journal").exists())
        assertFalse(File(sharedPrefsDir, "preferences.xml").exists())
        assertFalse(File(sharedPrefsDir, "secure_preferences.xml").exists())
        assertFalse(File(filesDir, "profiles/default").exists())
        // The base face entries are forgotten
        assertNull(store["displayName_default"])
        assertNull(store["lastUsed_default"])
        // The base always exists: the active slot is untouched, and the list
        // (which never lists the base) is intact
        assertEquals("default", store["activeProfile"])
        assertEquals("work\tBoulot", File(filesDir, "Profiles_names.txt").readText().trim())
        // The user profiles survive
        assertTrue(File(databasesDir, "data_work.db").exists())
        assertTrue(File(filesDir, "profiles/work/avatar.jpg").exists())
    }

    @Test
    fun resetProfilesOnTheBaseSucceedsOnAFreshInstallWithoutAnyBaseFiles() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["activeProfile"] = "work"

        val result = RescueFiles.resetProfiles(context, listOf("default"))

        assertTrue(result.isSuccess, "missing base files are not an error")
        assertEquals(1, result.getOrNull())
        assertEquals("work", store["activeProfile"])
        assertEquals("work", File(filesDir, "Profiles_names.txt").readText().trim())
    }

    // resetProfiles

    @Test
    fun resetProfilesWipesTheDataButKeepsTheProfileInTheList() {
        File(filesDir, "Profiles_names.txt").writeText("work\nhome\n")
        store["activeProfile"] = "work"
        seedProfileFiles("work", "data_work.db")
        seedProfileFiles("home", "data_home.db")

        val result = RescueFiles.resetProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // work's own files are gone
        assertFalse(File(databasesDir, "data_work.db").exists())
        assertFalse(File(sharedPrefsDir, "preferences_work.xml").exists())
        assertFalse(File(sharedPrefsDir, "secure_preferences_work.xml").exists())
        assertFalse(File(filesDir, "profiles/work").exists())
        // …but work is still a switchable profile: its names-file line survives
        assertEquals("work\nhome", File(filesDir, "Profiles_names.txt").readText().trim())
        // home is untouched
        assertTrue(File(databasesDir, "data_home.db").exists())
        assertTrue(File(filesDir, "profiles/home/avatar.jpg").exists())
        // the active slot is untouched (a reset profile still exists)
        assertEquals("work", store["activeProfile"])
    }

    @Test
    fun resetProfilesClearsTheDisplayNamesAndMirrorsItInTheNamesFile() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\nhome\tHome\n")
        store["displayName_work"] = "Boulot"
        store["lastUsed_work"] = 123L
        store["displayName_home"] = "Home"
        seedProfileFiles("work", "data_work.db")
        seedProfileFiles("home", "data_home.db")

        val result = RescueFiles.resetProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        // work's custom pseudo + last use are forgotten (factory state)
        assertNull(store["displayName_work"])
        assertNull(store["lastUsed_work"])
        // the names file mirrors the store: work's line loses its name, home keeps its
        assertEquals("work\nhome\tHome", File(filesDir, "Profiles_names.txt").readText().trim())
        // home's display name survives
        assertEquals("Home", store["displayName_home"])
    }

    @Test
    fun resetProfilesIsANoOpForAnEmptySelection() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")

        val result = RescueFiles.resetProfiles(context, emptyList())

        assertTrue(result.isSuccess)
        assertEquals(0, result.getOrNull())
        assertTrue(File(databasesDir, "data_work.db").exists())
        assertEquals("work", File(filesDir, "Profiles_names.txt").readText().trim())
    }

    // Profile reset backups + restore

    private fun backupDir(profile: String) = File(filesDir, "rescue_backups/profiles/$profile")

    private fun seedRegenerableCaches(): Pair<List<File>, List<File>> {
        val primary = tmp.resolve("primary-cache").apply { mkdirs() }
        val secondary = tmp.resolve("secondary-cache").apply { mkdirs() }
        every { context.externalCacheDir } returns primary
        every { context.externalCacheDirs } returns arrayOf(primary, secondary)
        File(filesDir, "Profiles_names.txt").writeText("work\nhome\n")
        invalidateProfileStorageIdentity(context, "work")
        val generation = profileStorageGeneration(context, "work")
        val roots = listOf(cacheDir, primary, secondary)
        fun cacheFiles(profile: String): List<File> = roots.map { root ->
            root.resolve("nzik-profile-network/$profile").dirWithFile("response.1").resolve("response.1")
        }
        fun metadata(name: String): File = sharedPrefsDir.resolve(name).apply { writeText(name) }
        val selected = cacheFiles("work") + listOf(
            metadata("image_cache_metadata_work_$generation.xml"),
            metadata("playlist_thumbnail_store_work_$generation.xml.bak"),
        )
        val retained = cacheFiles("home") + listOf(
            metadata("image_cache_metadata_home_legacy.xml"),
            metadata("playlist_thumbnail_store_work_legacy.xml"),
            metadata("image_cache_metadata.xml"),
        )
        return selected to retained
    }

    @Test
    fun resetPurgesEveryOwnedNetworkCacheAndArtworkMetadataWithoutRestoringThem() {
        val (selected, retained) = seedRegenerableCaches()
        seedProfileFiles("work", "data_work.db")

        assertEquals(1, RescueFiles.resetProfiles(context, listOf("work")).getOrThrow())
        assertTrue(selected.none(File::exists))
        assertTrue(retained.all(File::isFile))
        assertEquals(1, RescueFiles.restoreProfiles(context, listOf("work")).getOrThrow())
        assertTrue(selected.none(File::exists))
        assertTrue(retained.all(File::isFile))
        assertEquals("db", File(databasesDir, "data_work.db").readText())
    }

    @Test
    fun deletionPurgesEveryOwnedNetworkCacheAndArtworkMetadata() {
        val (selected, retained) = seedRegenerableCaches()

        assertEquals(1, RescueFiles.deleteProfiles(context, listOf("work")).getOrThrow())
        assertTrue(selected.none(File::exists))
        assertTrue(retained.all(File::isFile))
        assertEquals("home", File(filesDir, "Profiles_names.txt").readText().trim())
    }

    @Test
    fun resetAndRestoreSwapOnlyTheSelectedProfilesPlaylistCovers() {
        filesDir.resolve("Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")
        val work = filesDir.resolve("playlist-thumbnails/work/playlist_7").apply {
            parentFile?.mkdirs()
            writeText("work cover")
        }
        val base = filesDir.resolve("playlist-thumbnails/default/playlist_7").apply {
            parentFile?.mkdirs()
            writeText("base cover")
        }
        val legacy = filesDir.resolve("thumbnail/playlist_7").apply {
            parentFile?.mkdirs()
            writeText("legacy cover")
        }
        RescueFiles.resetProfiles(context, listOf("work")).getOrThrow()
        assertFalse(work.exists())
        assertEquals("base cover", base.readText())
        assertEquals("legacy cover", legacy.readText())

        RescueFiles.restoreProfiles(context, listOf("work")).getOrThrow()
        assertEquals("work cover", work.readText())
        assertEquals("base cover", base.readText())
        assertEquals("legacy cover", legacy.readText())
    }

    @Test
    fun resetProfilesBacksUpTheDataBeforeWiping() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\n")
        store["displayName_work"] = "Boulot"
        store["lastUsed_work"] = 123L
        seedProfileFiles("work", "data_work.db")

        val result = RescueFiles.resetProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        // The backup holds the database (original name, side files included)...
        assertEquals("db", File(backupDir("work"), "data_work.db").readText())
        assertEquals("wal", File(backupDir("work"), "data_work.db-wal").readText())
        assertEquals("shm", File(backupDir("work"), "data_work.db-shm").readText())
        // ...the settings XMLs under their stored names...
        assertEquals("<xml/>", File(backupDir("work"), "preferences_work.xml").readText())
        assertEquals("<xml/>", File(backupDir("work"), "secure_preferences_work.xml").readText())
        // ...the face files...
        assertTrue(File(backupDir("work"), "profile/avatar.jpg").exists())
        // ...and the face entries captured before the wipe
        assertEquals("name=Boulot\nlastUsed=123\n", File(backupDir("work"), "face_entries.txt").readText())
        // The live data is gone (the reset still happened)
        assertFalse(File(databasesDir, "data_work.db").exists())
        assertFalse(File(sharedPrefsDir, "preferences_work.xml").exists())
        assertFalse(File(filesDir, "profiles/work").exists())
    }

    @Test
    fun restoreProfilesBringsTheDataBack() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\nhome\n")
        store["displayName_work"] = "Boulot"
        store["lastUsed_work"] = 123L
        seedProfileFiles("work", "data_work.db")
        seedProfileFiles("home", "data_home.db")

        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isSuccess)
        val result = RescueFiles.restoreProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // The database is back (content + side files)
        assertEquals("db", File(databasesDir, "data_work.db").readText())
        assertEquals("wal", File(databasesDir, "data_work.db-wal").readText())
        assertEquals("shm", File(databasesDir, "data_work.db-shm").readText())
        // The settings XMLs are back
        assertEquals("<xml/>", File(sharedPrefsDir, "preferences_work.xml").readText())
        assertEquals("<xml/>", File(sharedPrefsDir, "secure_preferences_work.xml").readText())
        // The face files are back
        assertTrue(File(filesDir, "profiles/work/avatar.jpg").exists())
        // The face entries are re-applied (pseudo + last use) and mirrored in the names file
        assertEquals("Boulot", store["displayName_work"])
        assertEquals(123L, store["lastUsed_work"])
        assertEquals("work\tBoulot\nhome", File(filesDir, "Profiles_names.txt").readText().trim())
        // The other profile is untouched
        assertTrue(File(databasesDir, "data_home.db").exists())
    }

    @Test
    fun profileRestoreSwapsGitHubIdentityAndCredentialsTogether() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")
        val identity = File(sharedPrefsDir, "github_account_profile_work.xml").apply { writeText("identity A, invalidated token") }
        val identityBackup = File(sharedPrefsDir, "github_account_profile_work.xml.bak").apply { writeText("identity A, signed out") }
        val credentials = File(sharedPrefsDir, "secure_preferences_work.xml").apply { writeText("credentials A") }
        RescueFiles.resetProfiles(context, listOf("work")).getOrThrow()
        assertFalse(identity.exists())
        assertFalse(identityBackup.exists())
        identity.writeText("identity B")
        credentials.writeText("credentials B")

        RescueFiles.restoreProfiles(context, listOf("work")).getOrThrow()

        assertEquals("identity A, invalidated token", identity.readText())
        assertEquals("identity A, signed out", identityBackup.readText())
        assertEquals("credentials A", credentials.readText())
        RescueFiles.restoreProfiles(context, listOf("work")).getOrThrow()
        assertEquals("identity B", identity.readText())
        assertFalse(identityBackup.exists())
        assertEquals("credentials B", credentials.readText())
    }

    @Test
    fun olderVerifiedProfileSnapshotClearsTheNewerIdentityAndKeepsItForRollback() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")
        val credentials = File(sharedPrefsDir, "secure_preferences_work.xml").apply { writeText("credentials A") }
        RescueFiles.resetProfiles(context, listOf("work")).getOrThrow()
        val manifest = File(backupDir("work"), ".verified-reset")
        manifest.writeText(manifest.readLines().filterNot { " github_account_profile_work.xml" in it }.joinToString("\n"))
        val identity = File(sharedPrefsDir, "github_account_profile_work.xml").apply { writeText("identity B") }
        val identityBackup = File(sharedPrefsDir, "github_account_profile_work.xml.bak").apply { writeText("identity B backup") }
        credentials.writeText("credentials B")

        RescueFiles.restoreProfiles(context, listOf("work")).getOrThrow()

        assertFalse(identity.exists())
        assertFalse(identityBackup.exists())
        assertEquals("credentials A", credentials.readText())
        assertEquals("identity B", File(backupDir("work"), identity.name).readText())
        RescueFiles.restoreProfiles(context, listOf("work")).getOrThrow()
        assertEquals("identity B", identity.readText())
        assertEquals("identity B backup", identityBackup.readText())
        assertEquals("credentials B", credentials.readText())
    }

    @Test
    fun legacyProfileBackupCannotLeaveANewerGitHubIdentityOverRestoredCredentials() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        backupDir("work").mkdirs()
        File(backupDir("work"), "secure_preferences_work.xml").writeText("credentials A")
        val identity = File(sharedPrefsDir, "github_account_profile_work.xml").apply { writeText("identity B") }
        val identityBackup = File(sharedPrefsDir, "github_account_profile_work.xml.bak").apply { writeText("identity B backup") }

        RescueFiles.restoreProfiles(context, listOf("work")).getOrThrow()

        assertFalse(identity.exists())
        assertFalse(identityBackup.exists())
        assertEquals("credentials A", File(sharedPrefsDir, "secure_preferences_work.xml").readText())
    }

    @Test
    fun restoreProfilesParksTheFreshDatabaseAsTheNewBackup() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")

        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isSuccess)
        // The profile is used again after the reset: a fresh (empty) database appears.
        File(databasesDir, "data_work.db").writeText("fresh")
        File(databasesDir, "data_work.db-wal").writeText("fresh-wal")

        val result = RescueFiles.restoreProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        // The live database is the backed-up one...
        assertEquals("db", File(databasesDir, "data_work.db").readText())
        assertEquals("wal", File(databasesDir, "data_work.db-wal").readText())
        // ...and the fresh one becomes the new backup (the same ping-pong as restoreDatabase)
        assertEquals("fresh", File(backupDir("work"), "data_work.db").readText())
        assertEquals("fresh-wal", File(backupDir("work"), "data_work.db-wal").readText())
    }

    @Test
    fun restoreProfilesSkipsTheIdsWithoutABackup() {
        File(filesDir, "Profiles_names.txt").writeText("work\nhome\n")
        seedProfileFiles("work", "data_work.db")
        seedProfileFiles("home", "data_home.db")
        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isSuccess)

        // home and the base were never reset (no backup): only work restores
        val result = RescueFiles.restoreProfiles(context, listOf("work", "home", "default"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // home's data is untouched
        assertEquals("db", File(databasesDir, "data_home.db").readText())
    }

    @Test
    fun restoreProfilesIsANoOpForAnEmptySelection() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedProfileFiles("work", "data_work.db")

        val result = RescueFiles.restoreProfiles(context, emptyList())

        assertTrue(result.isSuccess)
        assertEquals(0, result.getOrNull())
        assertTrue(File(databasesDir, "data_work.db").exists())
    }

    @Test
    fun resetProfilesBacksUpTheBaseBeforeWiping() {
        store["displayName_default"] = "Moi"
        store["lastUsed_default"] = 42L
        seedBaseFiles()

        val result = RescueFiles.resetProfiles(context, listOf("default"))

        assertTrue(result.isSuccess)
        val baseBackup = backupDir("default")
        assertEquals("db", File(baseBackup, "data.db").readText())
        assertEquals("wal", File(baseBackup, "data.db-wal").readText())
        assertEquals("journal", File(baseBackup, "data.db-journal").readText())
        assertEquals("<xml/>", File(baseBackup, "preferences.xml").readText())
        assertEquals("<xml/>", File(baseBackup, "secure_preferences.xml").readText())
        assertTrue(File(baseBackup, "profile/avatar.jpg").exists())
        assertEquals("name=Moi\nlastUsed=42\n", File(baseBackup, "face_entries.txt").readText())
    }

    @Test
    fun restoreProfilesBringsTheBaseBack() {
        store["displayName_default"] = "Moi"
        store["lastUsed_default"] = 42L
        seedBaseFiles()

        assertTrue(RescueFiles.resetProfiles(context, listOf("default")).isSuccess)
        val result = RescueFiles.restoreProfiles(context, listOf("default"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // The base data is back (database + side files, settings, face)
        assertEquals("db", File(databasesDir, "data.db").readText())
        assertEquals("wal", File(databasesDir, "data.db-wal").readText())
        assertEquals("journal", File(databasesDir, "data.db-journal").readText())
        assertEquals("<xml/>", File(sharedPrefsDir, "preferences.xml").readText())
        assertEquals("<xml/>", File(sharedPrefsDir, "secure_preferences.xml").readText())
        assertTrue(File(filesDir, "profiles/default/avatar.jpg").exists())
        // The face entries are re-applied
        assertEquals("Moi", store["displayName_default"])
        assertEquals(42L, store["lastUsed_default"])
    }

    // Per-profile data (spec-profile-data-separation: the SEPARATE data is
    // wiped/backup'd with the profile, the SHARED items are never touched)

    @Test
    fun deleteProfileDataFilesWipesTheSeparateDataAndKeepsTheBase() {
        seedBaseData()
        seedSeparateData("work")

        val deleted = RescueFiles.deleteProfileDataFiles(context, "work")

        assertTrue(deleted > 0)
        // work's separate data is gone (the suffixed dirs + the index with its side file)
        assertFalse(File(cacheDir, "exo_downloads_work").exists())
        assertFalse(File(cacheDir, "exoplayer_work").exists())
        assertFalse(File(cacheDir, "coil_work").exists())
        assertFalse(File(filesDir, "app_covers_work").exists())
        assertFalse(File(filesDir, "waveforms_work").exists())
        assertFalse(File(databasesDir, "exoplayer_internal_work.db").exists())
        assertFalse(File(databasesDir, "exoplayer_internal_work.db-wal").exists())
        // The base keeps its unsuffixed locations (a separate cache never borrows them)
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        assertTrue(File(cacheDir, "exoplayer/stream.bin").exists())
        assertTrue(File(cacheDir, "coil/img.bin").exists())
        assertTrue(File(filesDir, "app_covers/cover.jpg").exists())
        assertTrue(File(filesDir, "waveforms/x.json").exists())
        assertTrue(File(databasesDir, "exoplayer_internal.db").exists())
    }

    @Test
    fun deleteProfileDataFilesNeverTouchesTheSharedItems() {
        store["share_downloads_work"] = true // downloads are shared with the base
        seedBaseData()
        seedSeparateData("work", downloads = false) // work's downloads ARE the base dir

        RescueFiles.deleteProfileDataFiles(context, "work")

        // The shared downloads stay with the base
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        // The separate items go
        assertFalse(File(cacheDir, "exoplayer_work").exists())
        assertFalse(File(cacheDir, "coil_work").exists())
        assertFalse(File(filesDir, "app_covers_work").exists())
        assertFalse(File(filesDir, "waveforms_work").exists())
        // The media cache is separate: its index lives in the suffixed database, purged
        assertFalse(File(databasesDir, "exoplayer_internal_work.db").exists())
    }

    @Test
    fun deleteProfileDataFilesIsANoOpForTheBase() {
        seedBaseData()

        val deleted = RescueFiles.deleteProfileDataFiles(context, "default")

        assertEquals(0, deleted, "the base locations are the unsuffixed ones: nothing to wipe")
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        assertTrue(File(filesDir, "waveforms/x.json").exists())
        assertTrue(File(databasesDir, "exoplayer_internal.db").exists())
    }

    @Test
    fun deleteProfileDataFilesWipesStaleSeparateDirsEvenWhenTheItemsAreSharedNow() {
        // The user opted both caches into sharing: the live data is the base's, but the
        // suffixed dirs + index left from the separate era are still the profile's own
        store["share_downloads_work"] = true
        store["share_media_cache_work"] = true
        seedBaseData()
        File(cacheDir, "exo_downloads_work").dirWithFile("old.bin")
        File(filesDir, "exoplayer_work").dirWithFile("old.bin") // a former Private location
        File(filesDir, "coil_work").dirWithFile("old.bin")
        File(databasesDir, "exoplayer_internal_work.db").writeText("stale")
        File(databasesDir, "exoplayer_internal_work.db-wal").writeText("wal")

        RescueFiles.deleteProfileDataFiles(context, "work")

        // The stale own-namespace data is gone (under BOTH bases, the index with its side file)
        assertFalse(File(cacheDir, "exo_downloads_work").exists())
        assertFalse(File(filesDir, "exo_downloads_work").exists())
        assertFalse(File(cacheDir, "exoplayer_work").exists())
        assertFalse(File(filesDir, "exoplayer_work").exists())
        assertFalse(File(filesDir, "coil_work").exists())
        assertFalse(File(databasesDir, "exoplayer_internal_work.db").exists())
        assertFalse(File(databasesDir, "exoplayer_internal_work.db-wal").exists())
        // The shared (base) data is untouched
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        assertTrue(File(cacheDir, "exoplayer/stream.bin").exists())
        assertTrue(File(databasesDir, "exoplayer_internal.db").exists())
    }

    @Test
    fun deleteProfilesPurgesTheSeparateDataAndForgetsTheShareFlags() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["share_media_cache_work"] = true // the streaming cache is shared with the base
        seedBaseData()
        seedSeparateData("work", mediaCache = false) // work's streaming cache IS the base dir

        val result = RescueFiles.deleteProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // The separate data is purged with the profile
        assertFalse(File(cacheDir, "exo_downloads_work").exists())
        assertFalse(File(cacheDir, "coil_work").exists())
        assertFalse(File(filesDir, "app_covers_work").exists())
        assertFalse(File(filesDir, "waveforms_work").exists())
        assertFalse(File(databasesDir, "exoplayer_internal_work.db").exists())
        // The shared streaming cache stays with the base
        assertTrue(File(cacheDir, "exoplayer/stream.bin").exists())
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        // The sharing flags are forgotten with the profile
        assertNull(store["share_media_cache_work"])
    }

    @Test
    fun resetProfilesBacksUpPrivateCacheBeforeWiping() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["share_media_cache_work"] = true
        seedBaseData()
        seedSeparateData("work", mediaCache = false)

        val result = RescueFiles.resetProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        val backup = backupDir("work")
        // The non-regenerable separate data is backed up (entries per spec)…
        assertEquals("x", File(backup, "downloads/dl.bin").readText())
        assertEquals("x", File(backup, "covers/cover.jpg").readText())
        assertEquals("x", File(backup, "waveforms/x.json").readText())
        // …including the suffixed index (side file included)…
        assertEquals("index", File(backup, "exoplayer_internal_work.db").readText())
        assertEquals("wal", File(backup, "exoplayer_internal_work.db-wal").readText())
        assertEquals("x", File(backup, "coil/img.bin").readText())
        // The live separate data is gone
        assertFalse(File(cacheDir, "exo_downloads_work").exists())
        assertFalse(File(cacheDir, "coil_work").exists())
        assertFalse(File(filesDir, "app_covers_work").exists())
        assertFalse(File(filesDir, "waveforms_work").exists())
        assertFalse(File(databasesDir, "exoplayer_internal_work.db").exists())
        // The shared + base data is untouched
        assertTrue(File(cacheDir, "exoplayer/stream.bin").exists())
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        // The sharing flags are forgotten (the restored data is separate)
        assertNull(store["share_media_cache_work"])
    }

    @Test
    fun resetProfilesNeverBacksUpTheSharedItems() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["share_downloads_work"] = true
        store["share_waveforms_work"] = true
        seedBaseData()
        seedSeparateData("work", downloads = false, waveforms = false)

        val result = RescueFiles.resetProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        val backup = backupDir("work")
        // Only the separate items are backed up
        assertEquals("x", File(backup, "covers/cover.jpg").readText())
        assertFalse(File(backup, "downloads").exists())
        assertFalse(File(backup, "waveforms").exists())
        // The suffixed index is still backed up: the media cache is separate
        assertEquals("index", File(backup, "exoplayer_internal_work.db").readText())
        // The shared items stay with the base
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        assertTrue(File(filesDir, "waveforms/x.json").exists())
        // Both flags are forgotten
        assertNull(store["share_downloads_work"])
        assertNull(store["share_waveforms_work"])
    }

    @Test
    fun restoreProfilesBringsTheSeparateDataBackAndParksTheFreshOne() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedSeparateData("work")

        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isSuccess)
        // The profile is used again after the reset: fresh separate data appears
        File(cacheDir, "exo_downloads_work").dirWithFile("fresh.bin")
        File(filesDir, "app_covers_work").dirWithFile("fresh.jpg")
        File(filesDir, "waveforms_work").dirWithFile("fresh.json")
        File(databasesDir, "exoplayer_internal_work.db").writeText("fresh")

        val result = RescueFiles.restoreProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())
        // The backed-up data is back live
        assertEquals("x", File(cacheDir, "exo_downloads_work/dl.bin").readText())
        assertEquals("x", File(filesDir, "app_covers_work/cover.jpg").readText())
        assertEquals("x", File(filesDir, "waveforms_work/x.json").readText())
        assertEquals("index", File(databasesDir, "exoplayer_internal_work.db").readText())
        // The fresh data becomes the new backup (the same ping-pong as the database reset)
        val backup = backupDir("work")
        assertEquals(listOf("fresh.bin"), File(backup, "downloads").list()?.toList())
        assertEquals(listOf("fresh.jpg"), File(backup, "covers").list()?.toList())
        assertEquals(listOf("fresh.json"), File(backup, "waveforms").list()?.toList())
        assertEquals("fresh", File(backup, "exoplayer_internal_work.db").readText())
        // No swap parking file is left behind
        assertFalse(File(databasesDir, "exoplayer_internal_work.db.swap").exists())
    }

    @Test
    fun restoreProfilesRestoresPrivateFilesWithoutReplacingTheSharedSource() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        seedBaseData()
        seedSeparateData("work")

        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isSuccess)
        // After the reset the user opts the images back into sharing: the backed-up
        // covers must not be restored into the base location the profile now shares
        store["share_images_work"] = true

        val result = RescueFiles.restoreProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        assertTrue(File(filesDir, "app_covers/cover.jpg").exists())
        assertEquals("x", File(filesDir, "app_covers_work/cover.jpg").readText())
        // The separate items are restored
        assertEquals("x", File(cacheDir, "exo_downloads_work/dl.bin").readText())
        assertEquals("x", File(filesDir, "waveforms_work/x.json").readText())
        assertEquals("index", File(databasesDir, "exoplayer_internal_work.db").readText())
    }

    @Test
    fun resetResumeKeepsBothDownloadRootsAndInactivePrivateCoversRestorable() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["share_images_work"] = true
        store["share_downloads_work"] = true
        seedBaseData()
        seedProfileFiles("work", "data_work.db")
        seedSeparateData("work")
        File(filesDir, "exo_downloads_work").dirWithFile("private.bin")
        every { context.deleteSharedPreferences("nzik_square_glass_v2_work") } returns false

        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isFailure)
        assertTrue(File(backupDir("work"), ".reset-pending").isFile)
        assertFalse(File(databasesDir, "data_work.db").exists())
        every { context.deleteSharedPreferences("nzik_square_glass_v2_work") } returns true
        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isSuccess)
        assertTrue(RescueFiles.restoreProfiles(context, listOf("work")).isSuccess)

        assertEquals("db", File(databasesDir, "data_work.db").readText())
        assertEquals("wal", File(databasesDir, "data_work.db-wal").readText())
        assertEquals("<xml/>", File(sharedPrefsDir, "preferences_work.xml").readText())
        assertEquals("x", File(cacheDir, "exo_downloads_work/dl.bin").readText())
        assertEquals("x", File(filesDir, "exo_downloads_work/private.bin").readText())
        assertEquals("x", File(filesDir, "app_covers_work/cover.jpg").readText())
        assertEquals("x", File(cacheDir, "exo_downloads/dl.bin").readText())
    }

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
