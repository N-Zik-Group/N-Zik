package app.n_zik.android.core.rescue.recovery

import app.n_zik.android.core.rescue.files.RescueFiles

import java.io.File

import android.content.Context
import io.mockk.every
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.core.rescue.files.RescueProfileFileFixtures
import app.n_zik.android.core.rescue.files.dirWithFile

internal class RescueSeparateProfileDataScenarios(
    private val context: Context,
    private val store: MutableMap<String, Any?>,
    private val filesDir: File,
    private val cacheDir: File,
    private val sharedPrefsDir: File,
    private val databasesDir: File,
    private val profileFiles: RescueProfileFileFixtures,
) {
    fun deleteProfileDataFilesWipesTheSeparateDataAndKeepsTheBase() {
        profileFiles.seedBaseData()
        profileFiles.seedSeparateData("work")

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

    fun deleteProfileDataFilesNeverTouchesTheSharedItems() {
        store["share_downloads_work"] = true // downloads are shared with the base
        profileFiles.seedBaseData()
        profileFiles.seedSeparateData("work", downloads = false) // work's downloads ARE the base dir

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

    fun deleteProfileDataFilesIsANoOpForTheBase() {
        profileFiles.seedBaseData()

        val deleted = RescueFiles.deleteProfileDataFiles(context, "default")

        assertEquals(0, deleted, "the base locations are the unsuffixed ones: nothing to wipe")
        assertTrue(File(cacheDir, "exo_downloads/dl.bin").exists())
        assertTrue(File(filesDir, "waveforms/x.json").exists())
        assertTrue(File(databasesDir, "exoplayer_internal.db").exists())
    }

    fun deleteProfileDataFilesWipesStaleSeparateDirsEvenWhenTheItemsAreSharedNow() {
        // The user opted both caches into sharing: the live data is the base's, but the
        // suffixed dirs + index left from the separate era are still the profile's own
        store["share_downloads_work"] = true
        store["share_media_cache_work"] = true
        profileFiles.seedBaseData()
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

    fun deleteProfilesPurgesTheSeparateDataAndForgetsTheShareFlags() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["share_media_cache_work"] = true // the streaming cache is shared with the base
        profileFiles.seedBaseData()
        profileFiles.seedSeparateData("work", mediaCache = false) // work's streaming cache IS the base dir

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

    fun resetProfilesBacksUpPrivateCacheBeforeWiping() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["share_media_cache_work"] = true
        profileFiles.seedBaseData()
        profileFiles.seedSeparateData("work", mediaCache = false)

        val result = RescueFiles.resetProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        val backup = profileFiles.backupDir("work")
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

    fun resetProfilesNeverBacksUpTheSharedItems() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["share_downloads_work"] = true
        store["share_waveforms_work"] = true
        profileFiles.seedBaseData()
        profileFiles.seedSeparateData("work", downloads = false, waveforms = false)

        val result = RescueFiles.resetProfiles(context, listOf("work"))

        assertTrue(result.isSuccess)
        val backup = profileFiles.backupDir("work")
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

    fun restoreProfilesBringsTheSeparateDataBackAndParksTheFreshOne() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        profileFiles.seedSeparateData("work")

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
        val backup = profileFiles.backupDir("work")
        assertEquals(listOf("fresh.bin"), File(backup, "downloads").list()?.toList())
        assertEquals(listOf("fresh.jpg"), File(backup, "covers").list()?.toList())
        assertEquals(listOf("fresh.json"), File(backup, "waveforms").list()?.toList())
        assertEquals("fresh", File(backup, "exoplayer_internal_work.db").readText())
        // No swap parking file is left behind
        assertFalse(File(databasesDir, "exoplayer_internal_work.db.swap").exists())
    }

    fun restoreProfilesRestoresPrivateFilesWithoutReplacingTheSharedSource() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        profileFiles.seedBaseData()
        profileFiles.seedSeparateData("work")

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

    fun resetResumeKeepsBothDownloadRootsAndInactivePrivateCoversRestorable() {
        File(filesDir, "Profiles_names.txt").writeText("work\n")
        store["share_images_work"] = true
        store["share_downloads_work"] = true
        profileFiles.seedBaseData()
        profileFiles.seedProfileFiles("work", "data_work.db")
        profileFiles.seedSeparateData("work")
        File(filesDir, "exo_downloads_work").dirWithFile("private.bin")
        every { context.deleteSharedPreferences("nzik_square_glass_v2_work") } returns false

        assertTrue(RescueFiles.resetProfiles(context, listOf("work")).isFailure)
        assertTrue(File(profileFiles.backupDir("work"), ".reset-pending").isFile)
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
}
