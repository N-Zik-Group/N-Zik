package app.n_zik.android.feature.backup.importing.components

import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

import app.n_zik.android.data.migration.RemovedSettingsMigration
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.profileSecurePrefs
import app.n_zik.android.data.settings.ytAuthUserKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.settings.ytDataSyncIdKey
import app.n_zik.android.data.settings.ytVisitorDataKey

/** Tests the profile targeting of the settings import (the "Import into which profile?" flow): [ImportSettings.onImport] routes every row into the requested profile's own prefs — the profiled plain prefs plus the profiled secure prefs — and leaves the base profile's prefs untouched when the target is not the base one, so a backup can be imported into an inactive profile. */
class ImportSettingsProfileTargetTest {

    private lateinit var files: File
    private lateinit var context: Context
    private lateinit var targetPlain: SharedPreferences
    private lateinit var targetPlainEditor: SharedPreferences.Editor
    private lateinit var targetSecure: SharedPreferences
    private lateinit var targetSecureEditor: SharedPreferences.Editor
    private lateinit var basePlain: SharedPreferences

    @BeforeEach
    fun setup() {
        files = Files.createTempDirectory("nzik-import-settings-target").toFile()
        files.resolve("Profiles_names.txt").writeText("work\n")
        context = mockk()
        every { context.applicationContext } returns context
        every { context.filesDir } returns files
        targetPlain = mockk()
        targetPlainEditor = mockk()
        every { targetPlain.edit() } returns targetPlainEditor
        every { targetPlainEditor.remove(any()) } returns targetPlainEditor
        every { targetPlainEditor.putString(any(), any()) } returns targetPlainEditor
        every { targetPlainEditor.putBoolean(any(), any()) } returns targetPlainEditor
        every { targetPlainEditor.commit() } returns true
        targetSecure = mockk()
        targetSecureEditor = mockk()
        every { targetSecure.edit() } returns targetSecureEditor
        every { targetSecureEditor.remove(any()) } returns targetSecureEditor
        every { targetSecureEditor.putString(any(), any()) } returns targetSecureEditor
        every { targetSecureEditor.commit() } returns true
        // The base profile's plain prefs — an import into "work" must not touch them
        basePlain = mockk()
        every { context.getSharedPreferences("preferences", Context.MODE_PRIVATE) } returns basePlain
        every { context.getSharedPreferences("preferences_work", Context.MODE_PRIVATE) } returns targetPlain
        // The keystore-backed secure prefs are mocked (a JVM has no keystore)
        mockkStatic("app.n_zik.android.data.profiles.preferences.ProfileSecurePrefsKt")
        every { profileSecurePrefs(any(), "work") } returns targetSecure
    }

    @AfterEach
    fun teardown() {
        unmockkAll()
    }

    @Test
    fun anImportIntoWorkWritesIntoWorkPrefsAndNotIntoTheBaseOnes() {
        val csv = """
            Type,Key,Value
            string,greet,hello
            boolean,flag,true
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        ImportSettings.onImport(context, ByteArrayInputStream(csv), "work")

        verify { targetPlainEditor.putString("greet", "hello") }
        verify { targetPlainEditor.putBoolean("flag", true) }
        verify { targetPlainEditor.commit() }
        RemovedSettingsMigration.REMOVED_KEYS.forEach { key ->
            verify(exactly = 1) { targetPlainEditor.remove(key) }
        }
        verify(exactly = 0) { targetSecureEditor.commit() }
        verify(exactly = 0) { basePlain.edit() }
    }

    @Test
    fun anEncryptedKeyIsRoutedToTheTargetProfilesSecurePrefs() {
        val csv = """
            Type,Key,Value
            string,$ytCookieKey,SID=abc
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        ImportSettings.onImport(context, ByteArrayInputStream(csv), "work")

        listOf(ytDataSyncIdKey, ytAuthUserKey, ytVisitorDataKey).forEach { key ->
            verify(exactly = 1) { targetSecureEditor.remove(key) }
        }
        verify { targetSecureEditor.putString(ytCookieKey, "SID=abc") }
        verify { targetSecureEditor.commit() }
        verify(exactly = 0) { targetPlainEditor.putString(any(), any()) }
    }

    @Test
    fun anImportIntoTheBaseWritesIntoTheBasePlainPrefs() {
        val csv = """
            Type,Key,Value
            string,greet,hello
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)
        // The base profile's plain prefs are the un-suffixed "preferences" file.
        val baseEditor = mockk<SharedPreferences.Editor>()
        every { baseEditor.remove(any()) } returns baseEditor
        every { baseEditor.putString(any(), any()) } returns baseEditor
        every { baseEditor.commit() } returns true
        every { basePlain.edit() } returns baseEditor

        ImportSettings.onImport(context, ByteArrayInputStream(csv), DEFAULT_PROFILE_ID)

        verify { baseEditor.putString("greet", "hello") }
        verify { baseEditor.commit() }
        verify(exactly = 0) { targetSecureEditor.commit() }
        verify(exactly = 0) { targetPlain.edit() }
    }
}
