package app.n_zik.android.core.rescue.recovery

import app.n_zik.android.core.rescue.files.RescueFiles

import java.io.File

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.core.rescue.files.RescueFilesProfileOpsTest

internal fun RescueFilesProfileOpsTest.resetBaseProfile() {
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
    assertFalse(File(databasesDir, "data.db").exists())
    assertFalse(File(databasesDir, "data.db-wal").exists())
    assertFalse(File(databasesDir, "data.db-journal").exists())
    assertFalse(File(sharedPrefsDir, "preferences.xml").exists())
    assertFalse(File(sharedPrefsDir, "secure_preferences.xml").exists())
    assertFalse(File(filesDir, "profiles/default").exists())
    assertNull(store["displayName_default"])
    assertNull(store["lastUsed_default"])
    assertEquals("default", store["activeProfile"])
    assertEquals("work\tBoulot", File(filesDir, "Profiles_names.txt").readText().trim())
    assertTrue(File(databasesDir, "data_work.db").exists())
    assertTrue(File(filesDir, "profiles/work/avatar.jpg").exists())
}

internal fun RescueFilesProfileOpsTest.resetBaseWithoutExistingFiles() {
    File(filesDir, "Profiles_names.txt").writeText("work\n")
    store["activeProfile"] = "work"

    val result = RescueFiles.resetProfiles(context, listOf("default"))

    assertTrue(result.isSuccess, "missing base files are not an error")
    assertEquals(1, result.getOrNull())
    assertEquals("work", store["activeProfile"])
    assertEquals("work", File(filesDir, "Profiles_names.txt").readText().trim())
}

internal fun RescueFilesProfileOpsTest.resetNamedProfileAndKeepItsSlot() {
    File(filesDir, "Profiles_names.txt").writeText("work\nhome\n")
    store["activeProfile"] = "work"
    seedProfileFiles("work", "data_work.db")
    seedProfileFiles("home", "data_home.db")

    val result = RescueFiles.resetProfiles(context, listOf("work"))

    assertTrue(result.isSuccess)
    assertEquals(1, result.getOrNull())
    assertFalse(File(databasesDir, "data_work.db").exists())
    assertFalse(File(sharedPrefsDir, "preferences_work.xml").exists())
    assertFalse(File(sharedPrefsDir, "secure_preferences_work.xml").exists())
    assertFalse(File(filesDir, "profiles/work").exists())
    assertEquals("work\nhome", File(filesDir, "Profiles_names.txt").readText().trim())
    assertTrue(File(databasesDir, "data_home.db").exists())
    assertTrue(File(filesDir, "profiles/home/avatar.jpg").exists())
    assertEquals("work", store["activeProfile"])
}

internal fun RescueFilesProfileOpsTest.resetProfileDisplayName() {
    File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\nhome\tHome\n")
    store["displayName_work"] = "Boulot"
    store["lastUsed_work"] = 123L
    store["displayName_home"] = "Home"
    seedProfileFiles("work", "data_work.db")
    seedProfileFiles("home", "data_home.db")

    val result = RescueFiles.resetProfiles(context, listOf("work"))

    assertTrue(result.isSuccess)
    assertNull(store["displayName_work"])
    assertNull(store["lastUsed_work"])
    assertEquals("work\nhome\tHome", File(filesDir, "Profiles_names.txt").readText().trim())
    assertEquals("Home", store["displayName_home"])
}

internal fun RescueFilesProfileOpsTest.resetEmptySelection() {
    File(filesDir, "Profiles_names.txt").writeText("work\n")
    seedProfileFiles("work", "data_work.db")

    val result = RescueFiles.resetProfiles(context, emptyList())

    assertTrue(result.isSuccess)
    assertEquals(0, result.getOrNull())
    assertTrue(File(databasesDir, "data_work.db").exists())
    assertEquals("work", File(filesDir, "Profiles_names.txt").readText().trim())
}
