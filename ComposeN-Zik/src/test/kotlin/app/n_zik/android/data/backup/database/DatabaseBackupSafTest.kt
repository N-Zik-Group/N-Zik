package app.n_zik.android.data.backup.database

import app.n_zik.android.data.backup.AutoBackupKind
import app.n_zik.android.data.backup.BackupManager
import app.n_zik.android.data.backup.autoBackupKindOf
import app.n_zik.android.data.backup.backupJpeg
import app.n_zik.android.data.backup.openBackupFixture

import app.n_zik.android.data.backup.automatic.OwnedAutoBackupRetention

import java.io.File
import java.io.FileNotFoundException
import java.io.RandomAccessFile
import java.util.zip.ZipFile
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import app.n_zik.android.BuildConfig
import app.n_zik.android.design.dialog.common.confirmation.RestartAppDialog
import app.n_zik.android.feature.backup.importing.components.ImportChainRunner
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.core.rescue.files.RescueFiles
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.profiles.preferences.PROFILE_NAMES_FILE_NAME
import app.n_zik.android.data.settings.showButtonPlayerDownloadKey
import app.n_zik.android.data.profiles.preferences.writeProfileEntries

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DatabaseBackupSafTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context: Context by lazy {
        val root = tmp.newFolder()
        object : ContextWrapper(RuntimeEnvironment.getApplication()) {
            // Keep native SQLite below Windows' path limit in Robolectric.
            override fun getCacheDir(): File = root.resolve("cache").apply { mkdirs() }
            override fun getFilesDir(): File = root.resolve("files").apply { mkdirs() }
            override fun getNoBackupFilesDir(): File = root.resolve("no-backup").apply { mkdirs() }
            override fun getDatabasePath(name: String): File =
                root.resolve("databases").apply { mkdirs() }.resolve(name)
        }
    }

    @Test
    fun `malformed combined settings leave active and inactive SQLite libraries intact`() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkObject(Toaster, Database)
        every { Toaster.e(any<String>()) } just Runs
        every { Database.isClosed } returns false
        RestartAppDialog.isActive = false
        try {
            context.writeProfileEntries(listOf("work" to "Work"))
            val registry = context.filesDir.resolve(PROFILE_NAMES_FILE_NAME).readText()
            val backup = tmp.newFile()
            openBackupFixture(context, backup).use {
                it.execSQL("INSERT INTO Playlist (id, name, isEditable) VALUES (7, 'Incoming playlist', 1)")
            }
            val badSettings = listOf(
                Triple("Int", "broken", "invalid"),
                Triple("String", showButtonPlayerDownloadKey, "false"),
                Triple("String", "githubBackupIdentity", """{"id":-1,"login":"creator"}"""),
            ).map { malformed ->
                tmp.newFile().apply {
                    outputStream().use { stream ->
                        RescueFiles.writeSettingsCsv(stream, listOf(Triple("String", "plainImport", "incoming"), malformed))
                    }
                }
            }
            for (profile in listOf("default", "work")) {
                val live = context.getDatabasePath(Database.fileNameForProfile(profile))
                openBackupFixture(context, live).use {
                    it.execSQL("INSERT INTO Playlist (id, name, isEditable) VALUES (7, 'Backup playlist', 1)")
                }
                val name = if (profile == "default") "preferences" else "preferences_$profile"
                val settings = context.getSharedPreferences(name, Context.MODE_PRIVATE)
                settings.edit().putString("plainImport", "existing").commit()

                for (badFile in badSettings) {
                    ImportChainRunner.runChain(
                        context, profile, Uri.fromFile(backup), Uri.fromFile(badFile), null,
                        onCompleted = { error("Invalid settings must stop the restore") },
                    )

                    assertPlaylist(live)
                    assertEquals("existing", settings.getString("plainImport", null))
                    assertEquals(registry, context.filesDir.resolve(PROFILE_NAMES_FILE_NAME).readText())
                    assertFalse(RestartAppDialog.isActive)
                }
            }
        } finally {
            unmockkObject(Toaster, Database)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `manual database export does not open or delete a selected document when its source disappears`() {
        val provider = registerProvider()
        provider.file.writeText("previous backup")
        createLibraryWithPlaylist()
        DatabaseBackup.prepareExport(context, "default").use { export ->
            assertTrue(export.file.delete())
            val result = runCatching { export.writeTo(context, provider.documentUri) }
            assertTrue(result.isFailure)
        }
        assertEquals(0, provider.openCount)
        assertFalse(provider.deletedBackup)
        assertEquals("previous backup", provider.file.readText())
    }

    @Test
    fun `manual export leaves a provider document in place if it rejects writing`() {
        val provider = registerProvider().apply { rejectBackupWrite = true }
        provider.file.writeText("previous backup")
        createLibraryWithPlaylist()
        DatabaseBackup.prepareExport(context, "default").use { export ->
            assertTrue(runCatching { export.writeTo(context, provider.documentUri) }.isFailure)
        }
        assertEquals(1, provider.openCount)
        assertFalse(provider.deletedBackup)
        assertEquals("previous backup", provider.file.readText())
    }

    @Test
    fun `automatic backup creates and writes a ZIP document using the same prepared export`() {
        val provider = registerProvider()
        val image = backupJpeg(Color.BLUE)
        createLibraryWithPlaylist()
        context.filesDir.resolve("playlist-thumbnails/default").apply { mkdirs() }.resolve("playlist_7").writeBytes(image)

        // BackupManager exposes the worker entry point as a suspend function.
        val success = runBlocking { BackupManager.executeBackup(context, "content://$AUTHORITY/tree/root") }

        assertTrue("ZIP backup failed after provider received MIME ${provider.mime}", success)
        assertEquals("application/zip", provider.mime)
        val name = checkNotNull(provider.displayName)
        assertEquals(AutoBackupKind.DATABASE, autoBackupKindOf(name))
        assertTrue(name.endsWith("_AutoBackup.zip"))
        assertEquals("default", RescueFiles.backupProfileTagOf(name, BuildConfig.APP_NAME))
        ZipFile(provider.file).use { archive ->
            val database = tmp.newFile()
            archive.getInputStream(archive.getEntry("database.db")).use { source ->
                database.outputStream().use { source.copyTo(it) }
            }
            assertPlaylist(database)
            assertArrayEquals(image, archive.getInputStream(archive.getEntry("thumbnail/playlist_7")).use { it.readBytes() })
        }
    }

    @Test
    fun `partial automatic backup deletes the incomplete document and records the completed database`() {
        val provider = registerProvider().apply { rejectSettingsWrite = true }
        createLibraryWithPlaylist()
        profileDataPrefs(context, "default").edit().putInt(BackupManager.PREF_TARGET, BackupManager.TARGET_BOTH).commit()

        val success = runBlocking { BackupManager.executeBackup(context, "content://$AUTHORITY/tree/root") }

        assertFalse(success)
        assertTrue(provider.deletedIncompleteSettings)
        assertPlaylist(provider.file)
        val receipts = context.noBackupFilesDir.resolve("owned-auto-backups").walkTopDown().filter {
            it.extension == "receipt"
        }.toList()
        assertEquals(1, receipts.size)
    }

    @Test
    fun `rescue imports a ZIP into the selected profile without replacing the active database`() {
        val provider = registerProvider()
        val image = backupJpeg(Color.RED)
        val active = createLibraryWithPlaylist()
        val previousActive = active.readBytes()
        context.filesDir.resolve("playlist-thumbnails/default").apply { mkdirs() }.resolve("playlist_7").writeBytes(image)
        DatabaseBackup.prepareExport(context, "default").use { export ->
            export.file.copyTo(provider.file, overwrite = true)
        }
        val activeThumbnail = context.filesDir.resolve("playlist-thumbnails/default/playlist_7")
        val activeImage = backupJpeg(Color.BLUE)
        activeThumbnail.writeBytes(activeImage)
        RescueFiles.initialize(context)
        RescueFiles.setRescueProfile("rescue-work")
        try {
            val selected = context.getDatabasePath(Database.fileNameForProfile("rescue-work"))
            assertFalse(selected.exists())

            RescueFiles.importDatabase(context, provider.documentUri).getOrThrow()

            assertPlaylist(selected)
            val restoredThumbnail = context.filesDir.resolve("playlist-thumbnails/rescue-work/playlist_7")
            assertArrayEquals(image, restoredThumbnail.readBytes())
            assertArrayEquals(activeImage, activeThumbnail.readBytes())
            assertArrayEquals(previousActive, active.readBytes())
        } finally {
            RescueFiles.setRescueProfile("default")
        }
    }

    @Test
    fun `rescue rejects a valid ZIP while the main process owns the database lease`() {
        val provider = registerProvider()
        val active = createLibraryWithPlaylist()
        val thumbnail = context.filesDir.resolve("playlist-thumbnails/default").apply { mkdirs() }.resolve("playlist_7")
        thumbnail.writeBytes(backupJpeg(Color.RED))
        DatabaseBackup.prepareExport(context, "default").use { export ->
            export.file.copyTo(provider.file, overwrite = true)
        }
        val currentImage = backupJpeg(Color.BLUE)
        thumbnail.writeBytes(currentImage)
        val currentDatabase = active.readBytes()
        RescueFiles.initialize(context)
        RescueFiles.setRescueProfile("default")

        RandomAccessFile(context.filesDir.resolve("database-main.lock"), "rw").use { handle ->
            handle.channel.lock().use {
                val failure = RescueFiles.importDatabase(context, provider.documentUri).exceptionOrNull()

                assertTrue("Unexpected import result: $failure", failure is IllegalStateException)
                assertEquals("The main process is using the database", failure?.message)
                assertEquals(0, provider.openCount)
            }
        }

        assertArrayEquals(currentDatabase, active.readBytes())
        assertArrayEquals(currentImage, thumbnail.readBytes())
    }

    @Test
    fun `automatic retention only removes verified outputs for the current profile and tree`() {
        val previous = checkNotNull(profileStorageIdentity(context, "default"))
        assertTrue(context.writeProfileEntries(listOf("travel" to "Travel")))
        val travel = checkNotNull(profileStorageIdentity(context, "travel"))
        val files = mutableMapOf<String, File>()
        val deleted = mutableListOf<String>()
        val provider = object : ContentProvider() {
            override fun onCreate() = true

            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? =
                files[DocumentsContract.getDocumentId(uri)]?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }

            override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
                if (method != "android:deleteDocument") return super.call(method, arg, extras)
                @Suppress("DEPRECATION")
                val uri = checkNotNull(extras?.getParcelable<Uri>("uri"))
                val id = DocumentsContract.getDocumentId(uri)
                files.remove(id)
                deleted += id
                return Bundle()
            }

            override fun getType(uri: Uri): String? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
            override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        }
        provider.attachInfo(context, ProviderInfo().apply {
            authority = AUTHORITY
            exported = true
        })
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider)
        val tree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root")
        fun output(id: String): OwnedAutoBackupRetention.Output {
            files[id] = tmp.newFile().apply { writeText("complete $id") }
            return OwnedAutoBackupRetention.Output(
                DocumentsContract.buildDocumentUriUsingTree(tree, id), AutoBackupKind.DATABASE,
            )
        }

        val old = output("old-default")
        val changed = output("changed-default")
        val otherProfile = output("old-travel")
        val foreign = output("N-Zik_default_2026-11-09_100000_AutoBackup.sqlite")
        OwnedAutoBackupRetention.recordAndPrune(context, previous, tree, listOf(old, changed), 5)
        OwnedAutoBackupRetention.recordAndPrune(context, travel, tree, listOf(otherProfile), 1)
        files.getValue("changed-default").writeText("replaced by the user")
        val latest = output("latest-default")
        OwnedAutoBackupRetention.recordAndPrune(context, previous, tree, listOf(latest), 1)

        assertEquals(listOf("old-default"), deleted)
        assertTrue(files.keys.containsAll(listOf("changed-default", "old-travel", "latest-default", DocumentsContract.getDocumentId(foreign.uri))))
    }

    private fun createLibraryWithPlaylist(): File =
        context.getDatabasePath(Database.fileNameForProfile("default")).apply {
            parentFile?.mkdirs()
            openBackupFixture(context, this).use {
                it.execSQL("INSERT INTO Playlist (id, name, isEditable) VALUES (7, 'Backup playlist', 1)")
            }
        }

    private fun assertPlaylist(file: File) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { database ->
            database.rawQuery("SELECT name FROM Playlist WHERE id = 7", null).use { rows ->
                assertTrue(rows.moveToFirst())
                assertEquals("Backup playlist", rows.getString(0))
            }
        }
    }

    private fun registerProvider(): TestBackupProvider = TestBackupProvider(tmp.newFile()).also { provider ->
        provider.attachInfo(context, ProviderInfo().apply {
            authority = AUTHORITY
            exported = true
            grantUriPermissions = true
        })
        ShadowContentResolver.registerProviderInternal(AUTHORITY, provider)
    }

    private class TestBackupProvider(val file: File) : ContentProvider() {
        val documentUri: Uri = Uri.parse("content://$AUTHORITY/tree/root/document/backup")
        private val failedSettingsUri = Uri.parse("content://$AUTHORITY/tree/root/document/failed-settings")
        var rejectSettingsWrite = false
        var rejectBackupWrite = false
        var deletedBackup = false
            private set
        var deletedIncompleteSettings = false
            private set
        var mime: String? = null
        var displayName: String? = null
        var openCount = 0
            private set

        override fun onCreate() = true

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            if (method == "android:deleteDocument") {
                @Suppress("DEPRECATION")
                val uri = extras?.getParcelable<Uri>("uri")
                if (uri == failedSettingsUri) deletedIncompleteSettings = true
                if (uri == documentUri) deletedBackup = true
                return Bundle()
            }
            if (method != "android:createDocument") return super.call(method, arg, extras)
            mime = extras?.getString("mime_type")
            displayName = extras?.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val created = if (rejectSettingsWrite && mime == "text/csv") failedSettingsUri else documentUri
            return Bundle().apply { putParcelable("uri", created) }
        }

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            openCount++
            if (uri == documentUri && rejectBackupWrite) throw FileNotFoundException("Provider rejected the write")
            if (uri == failedSettingsUri) throw FileNotFoundException("Settings provider rejected the write")
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
        }

        override fun getType(uri: Uri): String? = mime
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? = null
    }

    private companion object {
        const val AUTHORITY = "nzik.backup.tests"
    }
}
