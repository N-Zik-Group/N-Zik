package app.n_zik.android.feature.home.screen.ondevice

import android.app.Application
import android.content.ContentUris
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.data.ondevice.DEVICE_LIBRARY_ENABLED_KEY
import app.n_zik.android.data.ondevice.DeviceLibraryMediaObserver
import app.n_zik.android.data.ondevice.deviceAudioPermission
import app.n_zik.android.data.ondevice.scanDeviceLibrary
import app.n_zik.android.data.ondevice.scanDeviceLibraryResult
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.core.device.PathUtils
import app.n_zik.android.core.device.localAudioSelection
import app.n_zik.android.core.device.localAudioTitle
import app.n_zik.android.core.device.readDeviceLibrary
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.core.device.DeviceScan
import app.n_zik.android.core.device.DeviceSongOrder
import app.n_zik.android.feature.library.options.OnDeviceSongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Song
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import io.mockk.coEvery
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import app.n_zik.android.data.ondevice.LocalSongRefreshRequests
import app.n_zik.android.data.ondevice.localSongRefreshRequests

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OnDeviceScanAndFoldersTest {
    @Test
    fun selectionAdmitsUnclassifiedTracksAndExcludesSystemAudio() {
        SQLiteDatabase.create(null).use { database ->
            database.execSQL(
                """
                CREATE TABLE audio (id INTEGER, is_music INTEGER, duration INTEGER, mime_type TEXT,
                    is_alarm INTEGER, is_notification INTEGER, is_ringtone INTEGER)
                """.trimIndent()
            )
            database.execSQL(
                """
                INSERT INTO audio VALUES
                    (1, 0, 210000, 'audio/mpeg', 0, 0, 0),
                    (2, 0, 0, 'audio/flac', NULL, NULL, NULL),
                    (3, 1, 10000, 'audio/mpeg', 0, 0, 1),
                    (4, 0, 10000, 'audio/mpeg', 1, 0, 0),
                    (5, 0, 10000, 'audio/mpeg', 0, 1, 0)
                """.trimIndent()
            )

            database.rawQuery("SELECT id FROM audio WHERE $localAudioSelection ORDER BY id", null).use { cursor ->
                val ids = buildList {
                    while (cursor.moveToNext()) add(cursor.getInt(0))
                }
                assertEquals(listOf(1, 2), ids)
            }
        }
        assertEquals("track.mp3", localAudioTitle(" ", "track.mp3"))
    }

    @Test
    fun normalizesRelativePathsLegacyFileParentsAndMissingPaths() {
        assertEquals("Music/Live", PathUtils.normalizeFolder("/Music//Live/"))
        assertEquals("Music/Live", PathUtils.normalizeFolder("/storage/emulated/0/Music/Live/"))
        assertEquals("Music/Live", PathUtils.mediaFolder("/storage/emulated/0/Music/Live/song.mp3", true))
        assertEquals("", PathUtils.mediaFolder("/storage/emulated/0/song.mp3", true))
        assertEquals("", PathUtils.mediaFolder(null, false))
        assertEquals("Music/Live ", PathUtils.mediaFolder("Music/Live /", false))
    }

    @Test
    fun rootAndSiblingPathsRespectFolderBoundaries() {
        val paths = listOf("", "Music/Live", "Music/Live/Deep", "Music/Lives", "Music/Lively")
        assertEquals(listOf("Music"), PathUtils.getAvailablePaths(paths, ""))
        assertEquals(listOf("Deep"), PathUtils.getAvailablePaths(paths, "Music/Live"))
        assertTrue(PathUtils.isAtOrUnder("Music/Live/Deep", "Music/Live"))
        assertFalse(PathUtils.isAtOrUnder("Music/Lives", "Music/Live"))
        assertEquals("Music", PathUtils.childPath("", "Music"))
        assertEquals("", PathUtils.normalizeExclusion("/"))
        assertNull(PathUtils.normalizeExclusion("."))
        assertNull(PathUtils.normalizeExclusion("Music/.."))
    }

    @Test
    fun removableStorageHasSeparateFoldersAndHonorsExistingRelativeExclusions() {
        val removable = "abcd-1234/Music/Live"
        assertEquals(removable, PathUtils.mediaFolder("/storage/ABCD-1234/Music/Live/song.mp3", true))
        assertEquals(removable, PathUtils.mediaFolder("Music/Live/", false, "ABCD-1234"))
        assertEquals(listOf("Music", "abcd-1234"), PathUtils.getAvailablePaths(listOf(removable, "Music/Live"), ""))
        assertTrue(PathUtils.isExcluded(removable, setOf("Music/Live")))
        assertFalse(PathUtils.isExcluded("Music/Live", setOf(removable)))
    }

    @Test
    fun exclusionsMatchOnlyWholeAncestorsAndRespectVolumeScope() {
        val folders = setOf("Music/Live", "abcd-1234/Private", "Other")
        assertTrue(PathUtils.isExcluded("abcd-1234/Music/Live/Deep", folders))
        assertTrue(PathUtils.isExcluded("abcd-1234/Private/Live", folders))
        assertFalse(PathUtils.isExcluded("dcba-4321/Private/Live", folders))
        assertFalse(PathUtils.isExcluded("Music/Lives", folders))
        assertFalse(PathUtils.isExcluded("Music/Live", emptySet()))
        assertTrue(PathUtils.isExcluded("Music/Live", setOf("")))
        assertTrue(PathUtils.isExcluded("", setOf("")))
    }

    @Test
    fun startsAtConfiguredFolderAndRetainsOrResolvesTheCurrentFolderAfterRefresh() {
        val initial = listOf("Music/Live/Deep", "Music/Live/Other", "Music/Studio")
        val start = PathUtils.resolveFolder(initial, currentFolder = null, startFolder = "Music/Live/")
        assertEquals("Music/Live", start)
        val selected = PathUtils.childPath(start, "Deep")

        assertEquals(selected, PathUtils.resolveFolder(initial.reversed(), selected, "Music/Studio"))
        assertEquals(start, PathUtils.resolveFolder(initial.drop(1), selected, "Music/Studio"))
        assertEquals("", PathUtils.resolveFolder(listOf("Podcasts"), selected, "Music/Studio"))
    }

    @Test
    fun refreshRevisionIsRetainedForTheRequestedProfile() = runBlocking {
        val requests = LocalSongRefreshRequests()
        requests.request("default")
        requests.request("default")
        assertEquals(2L, requests.forProfile("default").first())
        assertEquals(0L, requests.forProfile("work").first())
    }

    @Test
    fun `settings scan result distinguishes a MediaStore failure from an empty library`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val owner = requireNotNull(ProfileWorkOwner.capture(app))
        profileDataPrefs(app, owner.id).edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).commit()
        shadowOf(app).grantPermissions(deviceAudioPermission)
        val error = IOException("MediaStore unavailable")

        mockkStatic(Context::readDeviceLibrary)
        try {
            coEvery { any<Context>().readDeviceLibrary() } throws error
            assertEquals(error, app.scanDeviceLibraryResult(refresh = true).exceptionOrNull())
            assertEquals(DeviceLibrarySnapshot(), app.scanDeviceLibrary())

            coEvery { any<Context>().readDeviceLibrary() } returns DeviceScan(emptyMap(), DeviceLibrarySnapshot())
            assertEquals(DeviceLibrarySnapshot(), app.scanDeviceLibraryResult(refresh = true).getOrThrow())
        } finally {
            unmockkStatic(Context::readDeviceLibrary)
        }
    }

    @Test
    fun audioChangesInvalidateTheBoundAndPermittedDeviceLibraryOnce() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val owner = requireNotNull(ProfileWorkOwner.capture(app))
        val prefs = profileDataPrefs(app, owner.id)
        val audioUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, 1L)
        val before = localSongRefreshRequests.current(owner.id)
        prefs.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).apply()
        shadowOf(app).grantPermissions(deviceAudioPermission)
        DeviceLibraryMediaObserver.ensureRegistered(app, owner)
        DeviceLibraryMediaObserver.ensureRegistered(app, owner)

        app.contentResolver.notifyChange(audioUri, null)
        assertEquals(before + 1L, localSongRefreshRequests.current(owner.id))

        prefs.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, false).apply()
        app.contentResolver.notifyChange(audioUri, null)
        assertEquals(before + 1L, localSongRefreshRequests.current(owner.id))

        prefs.edit().putBoolean(DEVICE_LIBRARY_ENABLED_KEY, true).apply()
        shadowOf(app).denyPermissions(deviceAudioPermission)
        app.contentResolver.notifyChange(audioUri, null)
        assertEquals(before + 1L, localSongRefreshRequests.current(owner.id))

        shadowOf(app).grantPermissions(deviceAudioPermission)
        setActiveProfile("work", app)
        app.contentResolver.notifyChange(audioUri, null)
        assertEquals(before + 1L, localSongRefreshRequests.current(owner.id))
    }

    @Test
    fun oneScanSupportsChangingSortAndDirection() {
        val first = Song.makePlaceholder("local:1").copy(title = "beta")
        val second = Song.makePlaceholder("local:2").copy(title = "Alpha")
        val scan = DeviceScan(
            mapOf(first to "Music", second to "Download"),
            DeviceLibrarySnapshot(),
            mapOf(first.id to DeviceSongOrder("Z", 5, 120), second.id to DeviceSongOrder("a", 9, 60)),
        )
        assertEquals(listOf(second, first), scan.sortedSongs(OnDeviceSongSortBy.Title, SortOrder.Ascending).keys.toList())
        assertEquals(listOf(first, second), scan.sortedSongs(OnDeviceSongSortBy.DateAdded, SortOrder.Ascending).keys.toList())
        assertEquals(listOf(second, first), scan.sortedSongs(OnDeviceSongSortBy.Album, SortOrder.Ascending).keys.toList())
        assertEquals(listOf(first, second), scan.sortedSongs(OnDeviceSongSortBy.Duration, SortOrder.Descending).keys.toList())
    }

    @Test
    fun completedFoldersAndSongsCanBeRestoredOnTheFirstFrameAfterReentry() {
        val scope = OnDeviceSongsProjectionScope(
            "default", OnDeviceSongSortBy.Title, SortOrder.Ascending, true, "/", false,
        )
        val song = Song.makePlaceholder("local:1")
        val cached = OnDeviceSongsProjection(scope, 2L, "", "Music", true, listOf("Live"), listOf(song))

        val restored = cached.takeIf { it.canRestore(scope, 2L, "", permissionGranted = true) }

        assertEquals("Music", restored?.path)
        assertEquals(listOf("Live"), restored?.folders)
        assertEquals(listOf(song), restored?.songs)
        assertTrue(
            cached.copy(hasDeviceSongs = false, folders = emptyList(), songs = emptyList())
                .canRestore(scope, 2L, "", permissionGranted = true),
        )
    }

    @Test
    fun `parental projection waits for stored titles and filters both markers in folders and flat view`() = runTest {
        val scope = OnDeviceSongsProjectionScope(
            "default", OnDeviceSongSortBy.Title, SortOrder.Ascending, true, "/", true,
        )
        val manuallyMarked = Song.makePlaceholder("local:1").copy(title = "Scan title")
        val bareMarker = Song.makePlaceholder("local:2").copy(title = "E:Marked")
        val ordinary = Song.makePlaceholder("local:3").copy(title = "Ordinary")
        val anotherFolder = Song.makePlaceholder("local:4").copy(title = "Another folder")
        val rows = mapOf(
            manuallyMarked to "Music", bareMarker to "Music", ordinary to "Music", anotherFolder to "Download",
        ).entries.toList()
        val edited = manuallyMarked.copy(title = "modified:e:Stored title")
        val stored = mapOf(edited.id to edited)
        val unfilteredScope = scope.copy(parentalControlEnabled = false)

        assertNull(projectOnDeviceSongs(rows, null, "Music", scope))
        assertEquals(listOf(ordinary), projectOnDeviceSongs(rows, stored, "Music", scope))
        assertEquals(
            listOf(ordinary, anotherFolder),
            projectOnDeviceSongs(rows, stored, "Music", scope.copy(showFolders = false)),
        )
        assertEquals(
            listOf(edited, bareMarker, ordinary),
            projectOnDeviceSongs(rows, stored, "Music", unfilteredScope),
        )
        assertEquals(
            listOf(manuallyMarked, bareMarker, ordinary),
            projectOnDeviceSongs(rows, null, "Music", unfilteredScope),
        )
        assertEquals(listOf(manuallyMarked, ordinary), projectOnDeviceSongs(rows, emptyMap(), "Music", scope))

        val cached = OnDeviceSongsProjection(scope, 2L, "", "Music", true, emptyList(), listOf(manuallyMarked))
        assertFalse(cached.canRestoreSongs(null))
        assertFalse(cached.canRestoreSongs(stored))
        assertTrue(cached.copy(songs = listOf(ordinary)).canRestoreSongs(stored))
    }

    @Test
    fun reentryIgnoresProjectionsFromAnotherProfileOrOutdatedInputs() {
        val scope = OnDeviceSongsProjectionScope(
            "default", OnDeviceSongSortBy.Title, SortOrder.Ascending, true, "/", false,
        )
        val cached = OnDeviceSongsProjection(scope, 2L, "", "", true, listOf("Music"), emptyList())

        assertFalse(cached.canRestore(scope, 2L, "", permissionGranted = false))
        assertFalse(cached.canRestore(scope, 3L, "", permissionGranted = true))
        assertFalse(cached.canRestore(scope, 2L, "live", permissionGranted = true))
        assertFalse(cached.canRestore(scope.copy(profile = "other"), 2L, "", permissionGranted = true))
        assertFalse(cached.canRestore(scope.copy(showFolders = false), 2L, "", permissionGranted = true))
        assertFalse(cached.canRestore(scope.copy(parentalControlEnabled = true), 2L, "", permissionGranted = true))
    }

    @Test
    fun `folder filtering and scroll keys agree for nested duplicate and empty paths`() {
        val scope = OnDeviceSongsProjectionScope(
            "default", OnDeviceSongSortBy.Title, SortOrder.Ascending, true, "/", false,
        )
        val paths = listOf("Music/Rock/Eighties", "Music/Live", "Musical/Other", "Music/Live/Night")
        val folders = scope.matchingFolders(paths, "Music", " ")
        assertEquals(listOf("Live", "Rock"), folders)
        assertEquals(listOf("Live"), scope.matchingFolders(paths, "Music", " LiV "))
        assertEquals(emptyList<String>(), scope.copy(showFolders = false).matchingFolders(paths, "Music", ""))
        val view = OnDeviceSongsProjection(scope, 4L, "", "Music", true, folders, emptyList())
        assertEquals(listOf("folder_paths", "folder:Music/Live", "folder:Music/Rock"), view.leadingKeys())
        assertEquals(emptyList<String>(), view.copy(folders = emptyList()).leadingKeys())
        assertEquals(emptyList<String>(), view.copy(scope = scope.copy(showFolders = false)).leadingKeys())
        assertEquals(listOf("folder_paths"), view.copy(folders = emptyList(), songs = listOf(Song.makePlaceholder("id"))).leadingKeys())
        assertEquals("folder:Music", deviceFolderKey("", "Music"))
    }
}
