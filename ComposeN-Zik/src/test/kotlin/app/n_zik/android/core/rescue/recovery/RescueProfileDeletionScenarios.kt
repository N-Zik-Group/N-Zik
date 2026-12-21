package app.n_zik.android.core.rescue.recovery

import app.n_zik.android.core.rescue.files.RescueFiles

import java.io.File

import io.mockk.every
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.core.rescue.files.RescueFilesProfileOpsTest

internal fun RescueFilesProfileOpsTest.purgesProfileIdentityAndFiles() {
    File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\nhome\n")
    store["displayName_work"] = "Boulot"
    store["lastUsed_work"] = 123L
    store["displayName_home"] = "Home"
    seedProfileFiles("work", "data_work.db")
    seedProfileFiles("home", "data_home.db")

    val result = RescueFiles.deleteProfiles(context, listOf("work"))

    assertTrue(result.isSuccess)
    assertEquals(1, result.getOrNull())
    // The names file keeps only the surviving profile because it mirrors the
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

internal fun RescueFilesProfileOpsTest.reportsGlassDeletionFailure() {
    File(filesDir, "Profiles_names.txt").writeText("work\n")
    seedProfileFiles("work", "data_work.db")
    every { context.deleteSharedPreferences("nzik_square_glass_v2_work") } returns false

    val result = RescueFiles.deleteProfiles(context, listOf("work"))

    assertTrue(result.isFailure, "a failed Glass deletion must not report a successful purge")
    assertEquals("Could not delete Glass settings", result.exceptionOrNull()?.message)
}

internal fun RescueFilesProfileOpsTest.reportsGlassResetFailure() {
    File(filesDir, "Profiles_names.txt").writeText("work\n")
    seedProfileFiles("work", "data_work.db")
    every { context.deleteSharedPreferences("nzik_square_glass_v2_work") } returns false

    val result = RescueFiles.resetProfiles(context, listOf("work"))

    assertTrue(result.isFailure, "a failed Glass deletion must not report a successful reset")
    assertEquals("Could not delete Glass settings", result.exceptionOrNull()?.message)
}

internal fun RescueFilesProfileOpsTest.returnsToBaseAfterActiveProfileDeletion() {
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

internal fun RescueFilesProfileOpsTest.preservesSurvivingActiveProfile() {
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

internal fun RescueFilesProfileOpsTest.ignoresBaseProfileDeletion() {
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

internal fun RescueFilesProfileOpsTest.ignoresEmptyProfileDeletion() {
    File(filesDir, "Profiles_names.txt").writeText("work\n")
    seedProfileFiles("work", "data_work.db")

    val result = RescueFiles.deleteProfiles(context, emptyList())

    assertTrue(result.isSuccess)
    assertEquals(0, result.getOrNull())
    assertEquals("work", File(filesDir, "Profiles_names.txt").readText().trim())
    assertTrue(File(databasesDir, "data_work.db").exists())
}
