package app.n_zik.android.feature.settings.components.data.space

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity

@OptIn(ExperimentalCoroutinesApi::class)
class DataStorageBreakdownTest {
    @Test
    fun `cleanup unions first matching generation per volume`() {
        val owner = ProfileStorageIdentity("id", "current")
        val profile = ProfileStorageUsage(owner, "Profile", emptyMap())
        val lyrics = profile.copy(fileCategories = setOf(StorageCategory.LYRICS))
        val covers = profile.copy(fileCategories = setOf(StorageCategory.COVERS))
        val old = covers.copy(identity = owner.copy(generation = "old"))
        val primary = StorageBreakdown(0L, emptyMap(), listOf(profile))
        val breakdown =
            primary.copy(
                otherVolumes = listOf(primary.copy(profiles = listOf(old, lyrics, covers))),
            )
        assertEquals(listOf(lyrics), breakdown.cleanupProfiles())
    }

    @Test
    fun lyricsPayloadCannotDoubleCountPhysicalStorage() {
        assertEquals(2048L, storagePayloadBytes(4096L, 2048L))
        assertEquals(4096L, storagePayloadBytes(4096L, 8192L))
        assertEquals(0L, storagePayloadBytes(4096L, -1L))
        assertFalse(StorageCategory.THEMES in storageAppCategories(isProfile = true))
        assertTrue(StorageCategory.THEMES in storageAppCategories(isProfile = false))
        assertTrue(StorageCategory.LYRICS in storageAppCategories(isProfile = true))
    }

    @Test
    fun profileChartOnlyUsesAllocatedAppCategories() {
        val volume = requireNotNull(partitionStorage(
            totalBytes = 1_000L,
            freeBytes = 700L,
            appBytes = mapOf(StorageCategory.IMAGES to 12L, StorageCategory.INSTALLATION to 8L),
        ))
        val chart = volume.displayChart(includeDevice = false)
        assertEquals(20L, chart.totalBytes)
        assertEquals(listOf(StorageCategory.IMAGES, StorageCategory.INSTALLATION), chart.bytes.keys.toList())
        assertEquals(listOf(0.6, 1.0), chart.chartSegments().map { it.endFraction })
        val total = volume.displayChart(includeDevice = true)
        assertEquals(listOf(StorageCategory.OTHER_USED, StorageCategory.IMAGES, StorageCategory.INSTALLATION, StorageCategory.FREE), total.bytes.keys.toList())
        assertEquals(1_000L, total.totalBytes)
    }

    @Test
    fun primaryEmulationGroupsDifferentDeviceIdsWithoutMergingSeparateVolumes() {
        val internal = storageVolumeIdentity(1, "41217664-9172-527a-b3d5-edabb50a7d69", false)
        val emulated = storageVolumeIdentity(2, null, true)
        val removable = storageVolumeIdentity(2, "1234-5678", false)
        assertEquals(internal, emulated)
        org.junit.Assert.assertNotEquals(internal, removable)
    }

    @Test
    fun usesTheSameProportionalEdgesForDrawingAndSelection() {
        val segments = requireNotNull(partitionStorage(
            totalBytes = 100L,
            freeBytes = 50L,
            appBytes = mapOf(StorageCategory.IMAGES to 10L, StorageCategory.DOWNLOADS to 15L),
        )).chartSegments()

        assertEquals(
            listOf(StorageCategory.IMAGES, StorageCategory.DOWNLOADS, StorageCategory.OTHER_USED, StorageCategory.FREE),
            segments.map { it.category },
        )
        assertEquals(listOf(0f, 20f, 50f, 100f), segments.map { it.startX(200f) })
        assertEquals(listOf(20f, 50f, 100f, 200f), segments.map { it.endX(200f) })
        assertEquals(StorageCategory.IMAGES, segments.categoryAt(0f, 200f))
        assertEquals(StorageCategory.IMAGES, segments.categoryAt(19.99f, 200f))
        assertEquals(StorageCategory.DOWNLOADS, segments.categoryAt(20f, 200f))
        assertEquals(StorageCategory.OTHER_USED, segments.categoryAt(50f, 200f))
        assertEquals(StorageCategory.FREE, segments.categoryAt(100f, 200f))
        assertEquals(StorageCategory.FREE, segments.categoryAt(200f, 200f))
        assertNull(segments.categoryAt(-0.01f, 200f))
        assertNull(segments.categoryAt(200.01f, 200f))
        assertNull(segments.categoryAt(0f, 0f))
    }

    @Test
    fun selectsOnlyTheNonzeroCategoryWhenItFillsTheBar() {
        val snapshot = requireNotNull(partitionStorage(100L, 0L, mapOf(StorageCategory.IMAGES to 100L)))
        val segments = snapshot.chartSegments()

        assertEquals(0L, snapshot.bytes.getValue(StorageCategory.FREE))
        assertEquals(listOf(StorageCategory.IMAGES), segments.map { it.category })
        assertEquals(StorageCategory.IMAGES, segments.categoryAt(73f, 73f))
    }

    @Test
    fun countsEmptyCacheInfrastructureAsOtherNzikData() {
        fun allocation(category: StorageCategory, name: String, directory: Boolean = false) =
            storageAllocationCategory(category, java.io.File(name), directory, size = 4096)

        assertEquals(StorageCategory.OTHER_NZIK, allocation(StorageCategory.IMAGES, "journal"))
        assertEquals(StorageCategory.OTHER_NZIK, allocation(StorageCategory.NETWORK, "orphan.cache"))
        assertEquals(StorageCategory.OTHER_NZIK, allocation(StorageCategory.STREAMING, "ab12.uid"))
        assertEquals(StorageCategory.OTHER_NZIK, allocation(StorageCategory.STREAMING, "unknown.exo"))
        assertEquals(StorageCategory.OTHER_NZIK, allocation(StorageCategory.DOWNLOADS, "exo_downloads", directory = true))
        assertEquals(StorageCategory.IMAGES, allocation(StorageCategory.IMAGES, "${"b".repeat(64)}.0"))
        assertEquals(StorageCategory.NETWORK, allocation(StorageCategory.NETWORK, "${"a".repeat(32)}.1"))
        assertEquals(StorageCategory.DOWNLOADS, allocation(StorageCategory.DOWNLOADS, "42.0.100.v3.exo"))

        val usage = requireNotNull(partitionStorage(
            30_000, 10_000,
            mapOf(allocation(StorageCategory.NETWORK, "journal") to 4096L),
        ))
        assertEquals(0L, usage.bytes.getValue(StorageCategory.NETWORK))
        assertEquals(4096L, usage.bytes.getValue(StorageCategory.OTHER_NZIK))
    }

    @Test
    fun countsOnlyFilesAtRecognizedDepthsInCleanupRoots() {
        val root = java.io.File("cache")
        fun measured(category: StorageCategory, name: String) =
            storageAllocationCategory(category, root.resolve(name), false, 4096L, cleanupRoot = root)

        assertEquals(StorageCategory.WAVEFORMS, measured(StorageCategory.WAVEFORMS, "track.json"))
        assertEquals(StorageCategory.OTHER_NZIK, measured(StorageCategory.WAVEFORMS, "other/track.json"))
        assertEquals(StorageCategory.OTHER_NZIK, measured(StorageCategory.IMAGES, "other/${"a".repeat(64)}.1"))
        assertEquals(StorageCategory.OTHER_NZIK, measured(StorageCategory.NETWORK, "other/${"a".repeat(32)}.1"))
        assertEquals(StorageCategory.DOWNLOADS, measured(StorageCategory.DOWNLOADS, "3/42.0.100.v3.exo"))
        assertEquals(StorageCategory.OTHER_NZIK, measured(StorageCategory.DOWNLOADS, "other/42.0.100.v3.exo"))
    }

    @Test
    fun partitionsCapacityWithDisjointAppDataAndResidual() {
        val app = mapOf(
            StorageCategory.IMAGES to 10L,
            StorageCategory.STREAMING to 15L,
            StorageCategory.DOWNLOADS to 20L,
            StorageCategory.COVERS to 25L,
            StorageCategory.WAVEFORMS to 30L,
            StorageCategory.OTHER_NZIK to 35L,
        )

        val result = requireNotNull(partitionStorage(totalBytes = 500L, freeBytes = 150L, appBytes = app))

        assertEquals(app, result.bytes.filterKeys { it in app })
        assertEquals(215L, result.bytes.getValue(StorageCategory.OTHER_USED))
        assertEquals(150L, result.bytes.getValue(StorageCategory.FREE))
        assertEquals(135L, result.nzikBytes)
        assertEquals(result.totalBytes, result.bytes.values.sum())
    }

    @Test
    fun keepsZeroSizeCategoriesInLegendOrder() {
        val result = requireNotNull(partitionStorage(100L, 100L, emptyMap()))

        assertEquals(StorageCategory.entries.toList(), result.bytes.keys.toList())
        assertEquals(StorageCategory.entries.map { if (it == StorageCategory.FREE) 100L else 0L }, result.bytes.values.toList())
        assertNotNull(partitionStorage(100L, 0L, mapOf(StorageCategory.OTHER_NZIK to 100L)))
    }

    @Test
    fun rejectsInvalidVolumeSamples() {
        assertNull(partitionStorage(0L, 0L, emptyMap()))
        assertNull(partitionStorage(100L, -1L, emptyMap()))
        assertNull(partitionStorage(100L, 101L, emptyMap()))
    }

    @Test
    fun rejectsInconsistentAppReadingsWithoutOverflow() {
        assertNull(partitionStorage(100L, 20L, mapOf(StorageCategory.DOWNLOADS to 81L)))
        assertNull(partitionStorage(100L, 20L, mapOf(StorageCategory.COVERS to -1L)))
        assertNull(
            partitionStorage(
                Long.MAX_VALUE,
                0L,
                mapOf(StorageCategory.DOWNLOADS to Long.MAX_VALUE, StorageCategory.COVERS to 1L),
            ),
        )
    }

    @Test
    fun classifiesActiveSharedAndLegacyCacheNamesInBothInternalRoots() {
        val directories = StorageDirectories(listOf("Work"))

        assertEquals(StorageCategory.STREAMING, directories.category("exoplayer", false, true, false))
        assertEquals(StorageCategory.STREAMING, directories.category("exoplayer", true, false, false))
        assertEquals(StorageCategory.IMAGES, directories.category("coil_Work", true, false, false))
        assertEquals(StorageCategory.DOWNLOADS, directories.category("exo_downloads_Previous Profile", false, true, false))
        assertEquals(StorageCategory.COVERS, directories.category("app_covers_Work", true, false, false))
        assertEquals(StorageCategory.WAVEFORMS, directories.category("waveforms", true, false, false))
        assertEquals(StorageCategory.OTHER_NZIK, directories.category("app_covers", false, true, false))
        assertEquals(StorageCategory.OTHER_NZIK, directories.category("exo_downloads", false, false, false))
    }

    @Test
    fun distinguishesKnownAudioTempPrefixesFromOtherFolders() {
        val directories = StorageDirectories(listOf("Work"))

        assertEquals(StorageCategory.DOWNLOADS, directories.category("exo_downloads18446744073709551615", false, true, true))
        assertEquals(StorageCategory.STREAMING, directories.category("exoplayer_Work3512175432", false, true, true))
        assertEquals(StorageCategory.OTHER_NZIK, directories.category("exoplayer3512175432", false, true, false))
        assertEquals(StorageCategory.OTHER_NZIK, directories.category("exoplayer123extra", false, true, true))
    }

    @Test
    fun samplesImmediatelyThenBacksOffOnlyWhileStorageIsUnchanged() = runTest {
        val first = requireNotNull(partitionStorage(100L, 80L, emptyMap()))
        val afterDownload = requireNotNull(partitionStorage(100L, 70L, mapOf(StorageCategory.DOWNLOADS to 10L)))
        val received = mutableListOf<StorageBreakdown?>()
        val readings = listOf(first, first, first, first, afterDownload, null, first)
        var attempts = 0
        val sample: suspend () -> StorageBreakdown? = { readings[attempts++] }
        val collection = launch { storageSamples(sample).collect { received += it } }

        runCurrent()
        assertEquals(1, attempts)
        assertEquals(listOf(first), received)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(2, attempts)
        advanceTimeBy(4_000)
        runCurrent()
        assertEquals(3, attempts)
        advanceTimeBy(8_000)
        runCurrent()
        assertEquals(4, attempts)
        assertEquals(listOf(first), received)
        advanceTimeBy(8_000)
        runCurrent()
        assertEquals(listOf(first, afterDownload), received)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf(first, afterDownload, null), received)

        collection.cancelAndJoin()
        advanceTimeBy(8_000)
        runCurrent()
        assertEquals(6, attempts)

        // Cleanup and resume each restart collection with an immediate sample.
        val afterCleanup = launch { storageSamples(sample).collect { received += it } }
        runCurrent()
        assertEquals(listOf(first, afterDownload, null, first), received)
        afterCleanup.cancelAndJoin()
    }
}
