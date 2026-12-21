package app.n_zik.android.core.rescue.snapshot

import app.n_zik.android.core.rescue.files.RescueFiles

import java.io.File

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.core.rescue.files.RescueFilesProfileOpsTest

internal fun RescueFilesProfileOpsTest.resetProfilesBacksUpTheDataBeforeWipingScenario() {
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

internal fun RescueFilesProfileOpsTest.restoreProfilesBringsTheDataBackScenario() {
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

internal fun RescueFilesProfileOpsTest.profileRestoreSwapsGitHubIdentityAndCredentialsTogetherScenario() {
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

internal fun RescueFilesProfileOpsTest.olderVerifiedProfileSnapshotClearsTheNewerIdentityAndKeepsItForRollbackScenario() {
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

internal fun RescueFilesProfileOpsTest.legacyProfileBackupCannotLeaveANewerGitHubIdentityOverRestoredCredentialsScenario() {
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

internal fun RescueFilesProfileOpsTest.restoreProfilesParksTheFreshDatabaseAsTheNewBackupScenario() {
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

internal fun RescueFilesProfileOpsTest.restoreProfilesSkipsTheIdsWithoutABackupScenario() {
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

internal fun RescueFilesProfileOpsTest.restoreProfilesIsANoOpForAnEmptySelectionScenario() {
    File(filesDir, "Profiles_names.txt").writeText("work\n")
    seedProfileFiles("work", "data_work.db")

    val result = RescueFiles.restoreProfiles(context, emptyList())

    assertTrue(result.isSuccess)
    assertEquals(0, result.getOrNull())
    assertTrue(File(databasesDir, "data_work.db").exists())
}

internal fun RescueFilesProfileOpsTest.resetProfilesBacksUpTheBaseBeforeWipingScenario() {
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

internal fun RescueFilesProfileOpsTest.restoreProfilesBringsTheBaseBackScenario() {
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
