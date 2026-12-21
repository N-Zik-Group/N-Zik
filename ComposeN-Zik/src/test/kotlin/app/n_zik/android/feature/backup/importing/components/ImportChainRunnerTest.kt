package app.n_zik.android.feature.backup.importing.components

import java.io.File
import java.io.IOException
import java.nio.file.Files

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.components.settings.appearance.preview.archive.PreparedThemeCollection
import app.n_zik.android.feature.settings.components.appearance.preview.archive.ThemeCollectionImport
import app.n_zik.android.components.settings.appearance.preview.archive.ThemeCollectionResult
import app.n_zik.android.components.settings.appearance.preview.archive.prepareSelectedThemeCollection
import app.n_zik.android.data.backup.database.DatabaseBackup
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME

// runBlocking preserves the real NzikDispatchers worker hops used by the import chain.
class ImportChainRunnerTest {

    private lateinit var files: File
    private lateinit var context: Context
    private lateinit var profilePrefs: SharedPreferences
    private lateinit var plainPrefs: SharedPreferences
    private lateinit var plainEditor: SharedPreferences.Editor
    private lateinit var onCompleted: () -> Unit

    @BeforeEach
    fun setup() {
        // The chain hops to NzikDispatchers.UI (= Dispatchers.Main): give it an
        // unconfined test dispatcher so the hops run inline on the test thread.
        Dispatchers.setMain(UnconfinedTestDispatcher())
        files = Files.createTempDirectory("nzik-import-chain").toFile()
        context = mockk()
        every { context.filesDir } returns files
        // The profile-aware prefs extension resolves the active profile via the
        // application context.
        every { context.applicationContext } returns context
        // The profile store: the base profile is active, no display names.
        profilePrefs = mockk()
        every { profilePrefs.getString(any(), any()) } answers { secondArg<String?>() }
        every { context.getSharedPreferences("profile_preferences", Context.MODE_PRIVATE) } returns profilePrefs
        plainPrefs = mockk()
        plainEditor = mockk(relaxed = true)
        every { plainPrefs.edit() } returns plainEditor
        every { plainPrefs.contains(any()) } returns false
        every { context.getSharedPreferences("preferences", Context.MODE_PRIVATE) } returns plainPrefs

        // The import entry points are stubbed: only the chain's control flow is under test.
        mockkObject(ImportDatabase.Companion)
        mockkObject(ImportSettings.Companion)
        mockkObject(DatabaseBackup)
        mockkObject(ProfileStateArchive)
        mockkObject(RescueFiles)
        every { RescueFiles.requireUnoccupiedProfileId(context, any()) } just Runs
        mockkObject(Database)
        every { Database.isClosed } returns false
        mockkObject(Toaster)
        every { Toaster.e(any<String>()) } just Runs
        every { Toaster.e(any<Int>()) } just Runs
        every { Toaster.i(any<String>()) } just Runs
        every { context.getString(any()) } answers { firstArg<Int>().toString() }
        every { context.getString(R.string.backup_restore_invalid_part, any<String>()) } returns "Invalid backup"
        every { context.getString(R.string.backup_restore_write_failure, any<String>()) } returns "Could not save backup"
        every { context.getString(R.string.backup_restore_partial_failure, any<String>(), any<String>()) } returns "Partial backup"

        onCompleted = mockk(relaxed = true)
        MainApplication.cookieStatus = MainApplication.CookieStatus.NOT_LOGGED_IN
        RestartAppDialog.isActive = false
    }

    @AfterEach
    fun teardown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    private fun mockUri(): Uri = mockk()

    private fun stubDatabase(uri: Uri, profile: String, installError: IOException? = null) {
        val prepared = mockk<DatabaseBackup.Restore>()
        every { prepared.close() } just Runs
        every { DatabaseBackup.prepareRestore(context, uri, profile) } returns prepared
        coEvery { ImportDatabase.install(context, profile, prepared, any(), any()) } answers {
            arg<() -> Unit>(3).invoke()
            installError?.let { throw it }
            arg<() -> Unit>(4).invoke()
        }
    }

    private fun stubSettings(uri: Uri, profile: String) {
        val prepared = mockk<PreparedSettings>()
        every { ImportSettings.prepare(context, uri, match { it.id == profile }) } returns prepared
        every { prepared.install(context, any(), any()) } answers {
            secondArg<(Int) -> Unit>()(R.string.settings_title)
            thirdArg<(Int) -> Unit>()(R.string.settings_title)
        }
    }

    @Test
    fun combinedImportSendsTheSelectedThemesAndSettingsToTheSameInactiveProfile() = runBlocking {
        val settings = mockUri()
        val selection = ThemeCollectionImport(mockUri(), setOf("selected:1"))
        mockkStatic(::prepareSelectedThemeCollection)
        val prepared = mockk<PreparedThemeCollection>()
        every { prepared.install() } returns ThemeCollectionResult(1, 0)
        every { prepared.close() } just Runs
        every { prepareSelectedThemeCollection(context, "work", selection) } returns prepared
        every { Toaster.s(any<String>()) } just Runs
        every { context.getString(R.string.theme_backup_import_success, 1, 0) } returns "Themes restored"
        every { context.getString(R.string.profile_base_name) } returns "Default"
        every { context.getString(R.string.backup_import_completed_profile, any<String>()) } returns "Import complete"
        stubSettings(settings, "work")

        ImportChainRunner.runChain(context, "work", null, settings, null, onCompleted, themes = selection)

        verify(exactly = 1) { prepareSelectedThemeCollection(context, "work", selection) }
        verify(exactly = 1) { prepared.install() }
        verify(exactly = 1) { ImportSettings.prepare(context, settings, any()) }
        verify(exactly = 1) { onCompleted() }
        assertFalse(RestartAppDialog.isActive)
    }

    @Test
    fun aDatabaseFailureStopsTheChainBeforeAnythingElseIsWritten() = runBlocking {
        val dbUri = mockUri()
        val stateUri = mockUri()
        every { DatabaseBackup.prepareRestore(context, dbUri, "default") } throws IOException("unreadable file")
        every { RescueFiles.readProfileState(context, stateUri) } returns ProfileStateArchive.Archive(emptyList(), emptyMap(), mapOf("default" to "Base"))

        ImportChainRunner.runChain(context, "default", dbUri, null, stateUri, onCompleted)

        // The host stays open for a retry, and nothing else was written.
        verify(exactly = 0) { onCompleted() }
        verify(exactly = 0) { ProfileStateArchive.apply(any(), any(), any()) }
        verify(exactly = 1) { Toaster.e("Invalid backup") }
        assertFalse(RestartAppDialog.isActive)
    }

    @Test
    fun aSettingsFailureStopsTheChainBeforeAnythingElseIsWritten() = runBlocking {
        val dbUri = mockUri()
        val settingsUri = mockUri()
        val stateUri = mockUri()
        stubDatabase(dbUri, "default")
        every { ImportSettings.prepare(context, settingsUri, any()) } throws IOException("bad csv")

        ImportChainRunner.runChain(context, "default", dbUri, settingsUri, stateUri, onCompleted)

        verify(exactly = 0) { onCompleted() }
        verify(exactly = 0) { DatabaseBackup.prepareRestore(any(), any<Uri>(), any()) }
        coVerify(exactly = 0) { ImportDatabase.install(any(), any(), any(), any(), any()) }
        verify(exactly = 1) { Toaster.e("Invalid backup") }
        assertFalse(RestartAppDialog.isActive)
    }

    @Test
    fun aDatabaseFailureThatClosedTheLiveDatabaseShowsTheRestartPrompt() = runBlocking {
        val dbUri = mockUri()
        // The failure happens after the live database was closed (the real importTo
        // checkpoints and closes it before replacing the file).
        every { Database.isClosed } returns true
        stubDatabase(dbUri, "default", IOException("disk write failed"))

        ImportChainRunner.runChain(context, "default", dbUri, null, null, onCompleted)

        verify(exactly = 0) { onCompleted() }
        assertTrue(RestartAppDialog.isActive)
    }

    @Test
    fun `new destination without profile state cannot overflow the registry`() = runBlocking {
        val registry = File(files, PROFILE_NAMES_FILE_NAME)
        val original = (1..256).joinToString("\n") { "local$it" }
        registry.writeText(original)
        val db = mockUri()
        stubDatabase(db, "target")

        ImportChainRunner.runChain(context, "target", db, null, null, onCompleted)

        verify { Toaster.e("Invalid backup") }
        coVerify(exactly = 0) { ImportDatabase.install(any(), any(), any(), any(), any()) }
        assertEquals(original, registry.readText())
    }

    @Test
    fun `standalone state validates the union before recovery without adding the selected target`() = runBlocking {
        val registry = File(files, PROFILE_NAMES_FILE_NAME)
        val original = (1..256).joinToString("\n") { "local$it" }
        registry.writeText(original)
        val state = mockUri()
        val archive = ProfileStateArchive.Archive(listOf("another" to "Another"), emptyMap())
        every { RescueFiles.readProfileState(context, state) } returns archive

        ImportChainRunner.runChain(context, "unused", null, null, state, onCompleted)

        verify { ProfileStateArchive.preflight(context, archive, null) }
        verify { Toaster.e("Invalid backup") }
        verify(exactly = 0) { ProfileStateArchive.apply(any(), any(), any()) }
        verify(exactly = 0) { RescueFiles.requireUnoccupiedProfileId(context, "unused") }
        assertEquals(original, registry.readText())
    }

    @Test
    fun `merged registry limit includes new target before installation`() = runBlocking {
        val registry = File(files, PROFILE_NAMES_FILE_NAME)
        val original = (1..255).joinToString("\n") { "local$it" }
        registry.writeText(original)
        val db = mockUri()
        val state = mockUri()
        stubDatabase(db, "target")
        every { RescueFiles.readProfileState(context, state) } returns
            ProfileStateArchive.Archive(listOf("another" to "Another"), emptyMap())

        ImportChainRunner.runChain(context, "target", db, null, state, onCompleted)

        verify { Toaster.e("Invalid backup") }
        coVerify(exactly = 0) { ImportDatabase.install(any(), any(), any(), any(), any()) }
        assertEquals(original, registry.readText())
    }

    @Test
    fun invalidProfileStateBlocksDatabaseReplacement() = runBlocking {
        val dbUri = mockUri()
        val stateUri = mockUri()
        stubDatabase(dbUri, "default")
        every { RescueFiles.readProfileState(context, stateUri) } returns ProfileStateArchive.Archive(emptyList(), emptyMap())

        ImportChainRunner.runChain(context, "default", dbUri, null, stateUri, onCompleted)

        verify(exactly = 0) { onCompleted() }
        assertFalse(RestartAppDialog.isActive)
        coVerify(exactly = 0) { ImportDatabase.install(any(), any(), any(), any(), any()) }
        verify { Toaster.e("Invalid backup") }
    }

    @Test
    fun aStorageFailureReportsCompletedPartsAndKeepsTheFlowOpen() = runBlocking {
        val dbUri = mockUri()
        val settingsUri = mockUri()
        val prepared = mockk<PreparedSettings>()
        stubDatabase(dbUri, "default")
        every { ImportSettings.prepare(context, settingsUri, any()) } returns prepared
        every { prepared.install(context, any(), any()) } answers {
            secondArg<(Int) -> Unit>()(R.string.settings_title)
            thirdArg<(Int) -> Unit>()(R.string.settings_title)
            secondArg<(Int) -> Unit>()(R.string.backup_restore_credentials)
            throw IOException("disk full")
        }

        ImportChainRunner.runChain(context, "default", dbUri, settingsUri, null, onCompleted)

        verify(exactly = 0) { onCompleted() }
        verify {
            context.getString(
                R.string.backup_restore_partial_failure,
                R.string.backup_restore_credentials.toString(),
                "${R.string.backup_target_database_label}, ${R.string.settings_title}",
            )
        }
        verify { Toaster.e("Partial backup") }
        assertTrue(RestartAppDialog.isActive)
    }

    @Test
    fun aSuccessfulImportIntoAnInactiveProfileClosesTheHostWithoutARestart() = runBlocking {
        val dbUri = mockUri()
        val settingsUri = mockUri()
        stubDatabase(dbUri, "work")
        stubSettings(settingsUri, "work")
        every { context.getString(R.string.profile_base_name) } returns "N-Zik Fan"
        every { context.getString(R.string.backup_import_completed_profile, "work") } returns "Imported into work"

        ImportChainRunner.runChain(context, "work", dbUri, settingsUri, null, onCompleted)

        verify { onCompleted() }
        assertFalse(RestartAppDialog.isActive)
        verify { Toaster.i("Imported into work") }
        // The target only existed in the picked files: it is registered in the profile
        // list, so the data written into it is not orphaned.
        val namesFile = File(files, PROFILE_NAMES_FILE_NAME)
        assertTrue(namesFile.exists())
        assertTrue(namesFile.readText().lineSequence().any { it.trim() == "work" })
    }

    @Test
    fun anImportIntoAnExistingProfileDoesNotDuplicateItsListLine() = runBlocking {
        val dbUri = mockUri()
        // "work" already exists locally (an old v1 line): the chain must not add it again.
        File(files, PROFILE_NAMES_FILE_NAME).writeText("work\n")
        stubDatabase(dbUri, "work")
        every { context.getString(R.string.profile_base_name) } returns "N-Zik Fan"
        every { context.getString(R.string.backup_import_completed_profile, "work") } returns "Imported into work"

        ImportChainRunner.runChain(context, "work", dbUri, null, null, onCompleted)

        verify { onCompleted() }
        val namesFile = File(files, PROFILE_NAMES_FILE_NAME)
        assertEquals(1, namesFile.readText().lineSequence().count { it.trim() == "work" })
    }

    @Test
    fun aSuccessfulDatabaseImportIntoTheActiveProfileResetsTheLoginState() = runBlocking {
        val dbUri = mockUri()
        stubDatabase(dbUri, "default")
        MainApplication.cookieStatus = MainApplication.CookieStatus.VALID

        ImportChainRunner.runChain(context, "default", dbUri, null, null, onCompleted)

        // The replaced live database means the login state is stale: fresh start.
        assertEquals(MainApplication.CookieStatus.NOT_LOGGED_IN, MainApplication.cookieStatus)
        verify(exactly = 0) { plainEditor.remove("ytCookieExpired") }
        verify { onCompleted() }
        assertTrue(RestartAppDialog.isActive)
    }

    @Test
    fun `database import into an active non base profile preserves expiry`() = runBlocking {
        val dbUri = mockUri()
        // "work" is the active profile: the expired-cookie flag lives in its own
        // preferences_work store, never the base-only "preferences" file.
        every { profilePrefs.getString(any(), any()) } returns "work"
        val workPlain = mockk<SharedPreferences>()
        val workEditor = mockk<SharedPreferences.Editor>(relaxed = true)
        every { workPlain.edit() } returns workEditor
        every { workPlain.contains(any()) } returns false
        every { context.getSharedPreferences("preferences_work", Context.MODE_PRIVATE) } returns workPlain
        File(files, PROFILE_NAMES_FILE_NAME).writeText("work\n")
        stubDatabase(dbUri, "work")
        MainApplication.cookieStatus = MainApplication.CookieStatus.VALID

        ImportChainRunner.runChain(context, "work", dbUri, null, null, onCompleted)

        assertEquals(MainApplication.CookieStatus.NOT_LOGGED_IN, MainApplication.cookieStatus)
        verify(exactly = 0) { workEditor.remove("ytCookieExpired") }
        verify(exactly = 0) { plainEditor.remove("ytCookieExpired") }
        verify { onCompleted() }
        assertTrue(RestartAppDialog.isActive)
    }
}
