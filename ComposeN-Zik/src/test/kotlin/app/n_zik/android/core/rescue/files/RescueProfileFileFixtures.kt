package app.n_zik.android.core.rescue.files

import android.content.Context
import app.n_zik.android.data.profiles.storage.invalidateProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileStorageGeneration
import io.mockk.every
import java.io.File

internal class RescueProfileFileFixtures(
    private val filesDir: File,
    private val cacheDir: File,
    private val sharedPrefsDir: File,
    private val databasesDir: File,
) {
    fun seedProfileFiles(profile: String, db: String, prefs: Boolean = true) {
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

    fun seedBaseFiles() {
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

    /** The SEPARATE (suffixed) data of [profile], per item (images = coil + covers). */
    fun seedSeparateData(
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

    /** The base (unsuffixed) data - the shared locations every shared item maps onto. */
    fun seedBaseData(streamingFileName: String = "stream.bin") {
        File(cacheDir, "exo_downloads").dirWithFile("dl.bin")
        File(cacheDir, "exoplayer").dirWithFile(streamingFileName)
        File(cacheDir, "coil").dirWithFile("img.bin")
        File(filesDir, "app_covers").dirWithFile("cover.jpg")
        File(filesDir, "waveforms").dirWithFile("x.json")
        File(databasesDir, "exoplayer_internal.db").writeText("base-index")
    }

    fun backupDir(profile: String) = File(filesDir, "rescue_backups/profiles/$profile")

    fun seedRegenerableCaches(tmp: File, context: Context): Pair<List<File>, List<File>> {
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
}

internal fun File.dirWithFile(name: String): File = apply {
    mkdirs()
    File(this, name).writeText("x")
}
