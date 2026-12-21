package app.n_zik.android.core.rescue.files

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Base64
import java.util.concurrent.CancellationException

import io.mockk.every
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.core.rescue.snapshot.ProfileStateArchiveTestFixtures.faceLine
import app.n_zik.android.core.rescue.snapshot.ProfileStateArchiveTestFixtures.nameLine
import app.n_zik.android.data.backup.archive.ProfileStateArchive
import app.n_zik.android.data.profiles.preferences.profileFaceUpdateTrigger
import app.n_zik.android.data.profiles.storage.profileStorageIdentity

/** Covers profile-state archives independently of the active rescue target. */
internal class RescueFilesProfileStateTest : RescueFilesProfileStateTestBase() {
    @Test
    fun exportWritesTheListLinesAndTheBase64FaceLines() {
        store["displayName_work"] = "Boulot"
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\njane\n")
        File(filesDir, "profiles/work/avatar.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(jpeg)
        }
        val target = File(tmp, "out.txt")
        every { resolver.openOutputStream(stateUri) } returns FileOutputStream(target)

        val result = RescueFiles.exportProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        val lines = target.readText().trim().lines()
        assertEquals(3, lines.size)
        assertEquals("work\tBoulot", lines[0])
        assertEquals("jane", lines[1])
        val face = lines[2]
        assertTrue(face.startsWith("__face__work\t"))
        assertArrayEquals(jpeg, Base64.getDecoder().decode(face.substringAfter('\t')))
    }

    @Test
    fun exportWritesNoFaceLineForProfilesWithoutAFace() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\njane\n")
        val target = File(tmp, "out.txt")
        every { resolver.openOutputStream(stateUri) } returns FileOutputStream(target)

        val result = RescueFiles.exportProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        val lines = target.readText().trim().lines()
        assertEquals(2, lines.size, "a list-only export is valid")
        assertFalse(lines.any { it.startsWith("__face__") })
        assertFalse(lines.any { it.startsWith("__name__") })
    }

    @Test
    fun exportWritesTheBaseNameLineWhenTheBaseWasRenamed() {
        store["displayName_default"] = "Moi"
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\n")
        val target = File(tmp, "out.txt")
        every { resolver.openOutputStream(stateUri) } returns FileOutputStream(target)

        val result = RescueFiles.exportProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        val lines = target.readText().trim().lines()
        assertTrue(
            lines.any { it == nameLine("default", "Moi") },
            "the renamed base must carry a __name__ line so its pseudo survives the import"
        )
        assertEquals(2, lines.size, "one list line + the base name line")
    }

    @Test
    fun exportWritesNoNameLineWhenTheBaseWasNeverRenamed() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\n")
        val target = File(tmp, "out.txt")
        every { resolver.openOutputStream(stateUri) } returns FileOutputStream(target)

        val result = RescueFiles.exportProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertFalse(target.readText().contains("__name__"), "no base name line when the base was never renamed")
    }

    @Test
    fun theBaseProfileFaceIsExportedEvenWhenAnotherProfileIsActive() {
        store["activeProfile"] = "work"
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\n")
        File(filesDir, "profiles/default/avatar.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(jpeg)
        }
        File(filesDir, "profiles/work/avatar.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(jpeg)
        }
        val target = File(tmp, "out.txt")
        every { resolver.openOutputStream(stateUri) } returns FileOutputStream(target)

        val result = RescueFiles.exportProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        val lines = target.readText().trim().lines()
        assertEquals(3, lines.size)
        val faceLines = lines.filter { it.startsWith("__face__") }
        assertEquals(2, faceLines.size)
        assertTrue(
            faceLines.any { it.startsWith("__face__default\t") },
            "the base face must be exported even when another profile is active"
        )
        assertTrue(faceLines.any { it.startsWith("__face__work\t") })
    }

    @Test
    fun exportFailsWhenThereIsNoState() {
        val result = RescueFiles.exportProfileState(context, stateUri)

        assertTrue(result.isFailure)
    }


    @Test
    fun importRestoresTheNamesFileTheDisplayNamesAndTheFaces() {
        val revision = profileFaceUpdateTrigger
        val source = File(tmp, "in.txt").apply {
            writeText("work\tBoulot\njane\n${faceLine("work", jpeg)}\n${faceLine("jane", jpeg)}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrNull()?.profiles)
        assertEquals(revision + 1, profileFaceUpdateTrigger)
        assertEquals(2, result.getOrNull()?.faces, "both listed faces are written")
        assertEquals("work\tBoulot\njane", File(filesDir, "Profiles_names.txt").readText())
        assertEquals("Boulot", store["displayName_work"])
        assertNull(store["displayName_jane"], "an id without a name must not create a stored name")
        assertArrayEquals(jpeg, File(filesDir, "profiles/work/avatar.jpg").readBytes())
        assertArrayEquals(jpeg, File(filesDir, "profiles/jane/avatar.jpg").readBytes())
    }

    @Test
    fun aLegacyListOnlyTxtRestoresTheListWithoutFaces() {
        val source = File(tmp, "in.txt").apply { writeText("work\tBoulot\njane\n") }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(2, result.getOrNull()?.profiles)
        assertEquals(0, result.getOrNull()?.faces, "a list-only archive carries no faces")
        assertEquals("work\tBoulot\njane", File(filesDir, "Profiles_names.txt").readText())
        assertFalse(File(filesDir, "profiles/work/avatar.jpg").exists())
    }

    @Test
    fun `cancelled profile installation does not publish a revision or switch profile`() {
        File(filesDir, "Profiles_names.txt").writeText("work\tWork")
        store["activeProfile"] = "work"
        val identity = profileStorageIdentity(context, "work")
        val revision = profileFaceUpdateTrigger
        val archive = ProfileStateArchive.readArchive("jane\n".byteInputStream())
        assertThrows(CancellationException::class.java) {
            ProfileStateArchive.apply(context, archive) { throw CancellationException() }
        }
        assertEquals(revision, profileFaceUpdateTrigger)
        assertEquals("work", store["activeProfile"])
        ProfileStateArchive.recover(context)
        assertEquals(revision, profileFaceUpdateTrigger)
        assertEquals("work", store["activeProfile"])
        assertEquals(identity, profileStorageIdentity(context, "work"))
    }

    @Test
    fun anEmptyFileFailsWithoutWriting() {
        every { resolver.openInputStream(stateUri) } returns ByteArrayInputStream(ByteArray(0))

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isFailure)
        assertFalse(File(filesDir, "Profiles_names.txt").exists())
    }

    @Test
    fun aFileWithOnlyUnsafeLinesFails() {
        every { resolver.openInputStream(stateUri) } returns ByteArrayInputStream("a/b\tName\n".toByteArray())

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isFailure)
        assertFalse(File(filesDir, "Profiles_names.txt").exists())
    }

    @Test
    fun anUnsafeFaceLineIsDroppedButTheListIsKept() {
        val source = File(tmp, "in.txt").apply {
            writeText("work\tBoulot\n${faceLine("a/b", jpeg)}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull()?.profiles)
        assertEquals(0, result.getOrNull()?.faces, "the unsafe face line is dropped")
        assertFalse(File(filesDir, "profiles/work/avatar.jpg").exists())
    }

    @Test
    fun aNonJpegFaceLineIsDroppedButTheListIsKept() {
        val source = File(tmp, "in.txt").apply {
            writeText("work\tBoulot\n${faceLine("work", notJpeg)}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull()?.profiles)
        assertEquals(0, result.getOrNull()?.faces, "the non-image face line is dropped")
        assertFalse(File(filesDir, "profiles/work/avatar.jpg").exists())
    }

    @Test
    fun aNonJpegFaceIsKeptWhenItIsARealImage() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
        val source = File(tmp, "in.txt").apply {
            writeText("${faceLine("default", png)}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess, "a base-only archive with a PNG face is a valid state")
        assertEquals(0, result.getOrNull()?.profiles, "a base-only archive lists no profile")
        assertEquals(1, result.getOrNull()?.faces, "the base face is counted (not a 0-import toast)")
        assertArrayEquals(png, File(filesDir, "profiles/default/avatar.jpg").readBytes())
    }

    @Test
    fun aNonBase64FaceLineIsDroppedButTheListIsKept() {
        val source = File(tmp, "in.txt").apply {
            writeText("work\tBoulot\n__face__work\t!!!not-base64!!!\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull()?.profiles)
        assertEquals(0, result.getOrNull()?.faces, "the non-base64 face line is dropped")
        assertFalse(File(filesDir, "profiles/work/avatar.jpg").exists())
    }

    @Test
    fun anOrphanFaceIsDroppedButTheBaseProfileFaceIsKept() {
        val source = File(tmp, "in.txt").apply {
            writeText("work\tBoulot\n${faceLine("ghost", jpeg)}\n${faceLine("default", jpeg)}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull()?.profiles)
        assertEquals(1, result.getOrNull()?.faces, "the orphan face is dropped, the base face is written")
        assertFalse(File(filesDir, "profiles/ghost/avatar.jpg").exists())
        assertArrayEquals(jpeg, File(filesDir, "profiles/default/avatar.jpg").readBytes())
    }

    @Test
    fun aMissingStreamFails() {
        every { resolver.openInputStream(stateUri) } returns null

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isFailure)
    }

    @Test
    fun aBaseOnlyArchiveRestoresTheBaseFaceWithoutWipingExistingProfiles() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\n")
        val source = File(tmp, "in.txt").apply { writeText("${faceLine("default", jpeg)}\n") }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess, "a base-only archive (empty list + base face) is a valid state")
        assertEquals("work\tBoulot", File(filesDir, "Profiles_names.txt").readText().trim())
        assertEquals(0, result.getOrNull()?.profiles)
        assertEquals(1, result.getOrNull()?.faces)
        assertArrayEquals(jpeg, File(filesDir, "profiles/default/avatar.jpg").readBytes())
    }

    @Test
    fun aBaseOnlyArchiveRestoresTheBaseCustomName() {
        File(filesDir, "Profiles_names.txt").writeText("work\tBoulot\n")
        val source = File(tmp, "in.txt").apply { writeText("${nameLine("default", "Moi")}\n") }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess, "a name-only base archive (no list, no face) is a valid state")
        assertEquals(0, result.getOrNull()?.profiles)
        assertEquals(0, result.getOrNull()?.faces)
        assertEquals(
            1, result.getOrNull()?.names,
            "the base name is restored (the toast must say base profile, not 0 profiles)"
        )
        assertEquals("Moi", store["displayName_default"], "the custom pseudo of the base is restored")
        assertEquals("work\tBoulot", File(filesDir, "Profiles_names.txt").readText().trim())
    }

    @Test
    fun aBaseOnlyArchiveRestoresTheBaseFaceAndTheBaseCustomName() {
        val source = File(tmp, "in.txt").apply {
            writeText("${faceLine("default", jpeg)}\n${nameLine("default", "Moi")}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(0, result.getOrNull()?.profiles)
        assertEquals(1, result.getOrNull()?.faces)
        assertEquals(1, result.getOrNull()?.names)
        assertArrayEquals(jpeg, File(filesDir, "profiles/default/avatar.jpg").readBytes())
        assertEquals("Moi", store["displayName_default"])
        assertFalse(File(filesDir, "Profiles_names.txt").exists(), "the base is never a list line")
    }

    @Test
    fun anUnsafeNameLineIsDroppedButTheListIsKept() {
        val source = File(tmp, "in.txt").apply {
            writeText("work\tBoulot\n${nameLine("a/b", "Moi")}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull()?.profiles)
        assertEquals(0, result.getOrNull()?.names, "the unsafe name line is dropped")
        assertNull(store["displayName_default"])
    }

    @Test
    fun anOrphanNameIsDroppedButTheBaseNameIsKept() {
        val source = File(tmp, "in.txt").apply {
            writeText("work\tBoulot\n${nameLine("ghost", "Moi")}\n${nameLine("default", "Moi")}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val result = RescueFiles.importProfileState(context, stateUri)

        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull()?.names, "the orphan name is dropped, the base name is restored")
        assertEquals("Moi", store["displayName_default"])
        assertNull(store["displayName_ghost"], "a name for a profile that does not exist must not be restored")
    }


    @Test
    fun readProfileStateEntriesCarriesTheListAndTheRenamedBase() {
        val source = File(tmp, "in.txt").apply {
            writeText("work\tBoulot\n${nameLine("default", "Moi")}\n")
        }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val entries = RescueFiles.readProfileStateEntries(context, stateUri)

        assertEquals(listOf("work" to "Boulot", "default" to "Moi"), entries)
    }

    @Test
    fun readProfileStateEntriesHasNoBaseRowForALegacyListOnlyFile() {
        val source = File(tmp, "in.txt").apply { writeText("work\tBoulot\n") }
        every { resolver.openInputStream(stateUri) } returns FileInputStream(source)

        val entries = RescueFiles.readProfileStateEntries(context, stateUri)

        assertEquals(listOf("work" to "Boulot"), entries, "no base name line -> no base row")
    }

    @Test
    fun readProfileStateEntriesReturnsEmptyWhenTheStreamIsMissing() {
        every { resolver.openInputStream(stateUri) } returns null

        val entries = RescueFiles.readProfileStateEntries(context, stateUri)

        assertTrue(entries.isEmpty(), "an unreadable file must not crash the dialog")
    }


    @Test
    fun hasStateIsTrueWhenOnlyTheBaseWasRenamed() {
        store["displayName_default"] = "Moi"

        assertTrue(ProfileStateArchive.hasState(context))
        val output = ByteArrayOutputStream()
        ProfileStateArchive.writeArchive(context, output)
        assertEquals(nameLine("default", "Moi"), output.toString("UTF-8").trim())
    }

    @Test
    fun hasStateIsTrueWhenOnlyAFaceExists() {
        File(filesDir, "profiles/default/avatar.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(jpeg)
        }

        assertTrue(ProfileStateArchive.hasState(context))
    }

    @Test
    fun restoreKeepsOmittedLocalProfilesAndTheirGenerations() {
        val registry = File(filesDir, "Profiles_names.txt")
        registry.writeText("active\tActive\nold\tOld")
        store["activeProfile"] = "active"
        store["displayName_active"] = "Active"
        store["displayName_old"] = "Old"
        val oldIdentity = profileStorageIdentity(context, "old")
        val activeIdentity = profileStorageIdentity(context, "active")
        every { resolver.openInputStream(stateUri) } returns ByteArrayInputStream("new\tNew".toByteArray())

        RescueFiles.importProfileState(context, stateUri).getOrThrow()

        assertEquals("active", store["activeProfile"])
        assertEquals(activeIdentity, profileStorageIdentity(context, "active"))
        assertEquals(oldIdentity, profileStorageIdentity(context, "old"))
        assertEquals(listOf("active\tActive", "old\tOld", "new\tNew"), registry.readLines())
    }

    @Test
    fun restoreDoesNotAttachAnUnregisteredLibraryToANewGeneration() {
        val oldDatabase = context.getDatabasePath("data_old.db").apply { writeText("private library") }
        every { resolver.openInputStream(stateUri) } returns ByteArrayInputStream("old\tRestored".toByteArray())

        assertTrue(RescueFiles.importProfileState(context, stateUri).isFailure)

        assertEquals("private library", oldDatabase.readText())
        assertFalse(File(filesDir, "Profiles_names.txt").exists())
    }

    @Test
    fun `rejects an oversized registry union before staging`() {
        val registry = filesDir.resolve("Profiles_names.txt")
        val original = (1..129).joinToString("\n") { "local$it" }
        registry.writeText(original)
        val incoming = (1..128).joinToString("\n") { "new$it" }
        every { resolver.openInputStream(stateUri) } returns incoming.byteInputStream()

        assertTrue(RescueFiles.importProfileState(context, stateUri).isFailure)
        assertEquals(original, registry.readText())
        assertFalse(filesDir.resolve("profile-storage-generations/new1").exists())
        assertTrue(store.isEmpty())
    }

    @Test
    fun `repeated import reserves stored names and visible fallback IDs and the base name`() {
        val registry = filesDir.resolve("Profiles_names.txt")
        registry.writeText("one\tOld\ntwo\tAlex (2)\nSam\tAncien")
        store["displayName_one"] = "Alex"
        store["displayName_default"] = "Base"
        val incoming = "three\tOther\nfour\tbase\nfive\tsam\n" + nameLine("three", "alex")
        every { resolver.openInputStream(stateUri) } answers { incoming.byteInputStream() }

        repeat(2) { RescueFiles.importProfileState(context, stateUri).getOrThrow() }

        assertEquals("one\tAlex\ntwo\tAlex (2)\nSam\tAncien\nthree\talex (3)\nfour\tbase (2)\nfive\tsam (2)", registry.readText())
        assertNull(store["displayName_Sam"])
        assertEquals("sam (2)", store["displayName_five"])
        assertEquals("alex (3)", store["displayName_three"])
        assertEquals("base (2)", store["displayName_four"])
        val output = ByteArrayOutputStream()
        ProfileStateArchive.writeArchive(context, output)
        val archive = ProfileStateArchive.readArchive(output.toByteArray().inputStream())
        assertEquals("alex (3)", archive.entries.toMap()["three"])
        assertEquals("Ancien", archive.entries.toMap()["Sam"])
        assertEquals("sam (2)", archive.entries.toMap()["five"])
    }

    @Test
    fun `unreadable registry blocks merge and export before opening the destination`() {
        val registry = filesDir.resolve("Profiles_names.txt").apply { mkdir() }
        store["displayName_default"] = "Base"
        every { resolver.openInputStream(stateUri) } returns "new\tName".byteInputStream()

        assertTrue(RescueFiles.importProfileState(context, stateUri).isFailure)
        assertTrue(RescueFiles.exportProfileState(context, stateUri).isFailure)
        verify(exactly = 0) { resolver.openOutputStream(stateUri) }
        assertTrue(registry.isDirectory)
        assertNull(store["displayName_new"])
    }

    @Test
    fun `base avatar counts toward the merged limit`() {
        val base = filesDir.resolve("profiles/default/avatar.jpg")
        base.parentFile?.mkdirs()
        base.writeBytes(jpeg)
        val incoming = (1..256).joinToString("\n") { "id$it\n" + faceLine("id$it", jpeg) }
        every { resolver.openInputStream(stateUri) } returns incoming.byteInputStream()

        assertTrue(RescueFiles.importProfileState(context, stateUri).isFailure)
        assertArrayEquals(jpeg, base.readBytes())
        assertFalse(filesDir.resolve("Profiles_names.txt").exists())
    }
}
