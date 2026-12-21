package app.n_zik.android.data.backup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import app.n_zik.android.BuildConfig
import app.n_zik.android.data.profiles.preferences.isProfileIdSafe

class AutoBackupFileNameTest {

    private val date = "2026-09-29_120000"

    // File name builder

    @Test
    fun `database backup name carries the active profile`() {
        assertEquals(
            "N-Zik_work_${date}_AutoBackup.sqlite",
            autoBackupFileName("N-Zik", "work", date, AutoBackupKind.DATABASE)
        )
    }

    @Test
    fun `base profile backup name carries the default id`() {
        assertEquals(
            "N-Zik_default_${date}_AutoBackup.sqlite",
            autoBackupFileName("N-Zik", "default", date, AutoBackupKind.DATABASE)
        )
    }

    @Test
    fun `settings backup name carries the active profile`() {
        assertEquals(
            "N-Zik_work_${date}_Settings_AutoBackup.csv",
            autoBackupFileName("N-Zik", "work", date, AutoBackupKind.SETTINGS)
        )
    }

    @Test
    fun `profile state backup name carries the active profile`() {
        assertEquals(
            "N-Zik_work_${date}_Profiles_AutoBackup.txt",
            autoBackupFileName("N-Zik", "work", date, AutoBackupKind.PROFILE_STATE)
        )
    }

    // Historical names are fixtures only. Retention uses storage ownership.

    @Test
    fun `legacy database backup name is still recognized`() {
        assertEquals(AutoBackupKind.DATABASE, autoBackupKindOf("N-Zik_${date}_AutoBackup.sqlite"))
    }

    @Test
    fun `legacy settings backup name is still recognized`() {
        assertEquals(AutoBackupKind.SETTINGS, autoBackupKindOf("N-Zik_${date}_Settings_AutoBackup.csv"))
    }

    @Test
    fun `profiled database backup name is recognized`() {
        assertEquals(AutoBackupKind.DATABASE, autoBackupKindOf("N-Zik_work_${date}_AutoBackup.sqlite"))
    }

    @Test
    fun `profile state backup name is recognized`() {
        assertEquals(AutoBackupKind.PROFILE_STATE, autoBackupKindOf("N-Zik_work_${date}_Profiles_AutoBackup.txt"))
    }

    @Test
    fun `a legacy face auto backup name is recognized as the profile state`() {
        assertEquals(AutoBackupKind.PROFILE_STATE, autoBackupKindOf("N-Zik_work_${date}_Face_AutoBackup.jpg"))
    }

    @Test
    fun `non backup names are not recognized`() {
        assertNull(autoBackupKindOf("notes.txt"))
        assertNull(autoBackupKindOf("N-Zik_${date}_AutoBackup_notes.txt"))
        assertNull(autoBackupKindOf("data.db"))
        assertNull(autoBackupKindOf(""))
    }
}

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
