package app.n_zik.android.core.rescue.recovery

import app.n_zik.android.core.rescue.files.RescueFiles

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.core.rescue.files.RescueFilesProfileOpsTest

internal fun RescueFilesProfileOpsTest.resetPurgesEveryOwnedNetworkCacheAndArtworkMetadataWithoutRestoringThemScenario(seedRegenerableCaches: () -> Pair<List<File>, List<File>>) {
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

internal fun RescueFilesProfileOpsTest.deletionPurgesEveryOwnedNetworkCacheAndArtworkMetadataScenario(seedRegenerableCaches: () -> Pair<List<File>, List<File>>) {
    val (selected, retained) = seedRegenerableCaches()

    assertEquals(1, RescueFiles.deleteProfiles(context, listOf("work")).getOrThrow())
    assertTrue(selected.none(File::exists))
    assertTrue(retained.all(File::isFile))
    assertEquals("home", File(filesDir, "Profiles_names.txt").readText().trim())
}

internal fun RescueFilesProfileOpsTest.resetAndRestoreSwapOnlyTheSelectedProfilesPlaylistCoversScenario() {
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
