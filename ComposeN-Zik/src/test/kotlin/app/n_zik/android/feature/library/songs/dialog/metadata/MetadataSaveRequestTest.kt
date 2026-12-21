package app.n_zik.android.feature.library.songs.dialog.metadata

import java.nio.file.Files
import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.data.metadata.EXPLICIT_CLEAR_PREFIX
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.metadata.hasExplicitClearPrefix
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.models.Song

class MetadataSaveRequestTest {
    private fun field(key: String, text: String, cover: Boolean = false, rawId: String = key.lowercase()) =
        EditMetadataDialog.EditableField(key, rawId, TextFieldValue(text), isStandardTag = !cover, isCoverArt = cover)

    private fun request() = MetadataSaveRequest(
        Song("local:123", "Original", "Artist", "1:00", null),
        "profile-one", 7, "original.mp3", emptyList(), null
    )

    @Test
    fun `loading places existing fields before empty fields and keeps cover first`() {
        val ordered = orderEditableMetadataFields(listOf(
            field("TITLE", ""),
            field("CUSTOM", "Custom"),
            field("ARTIST", "Artist"),
            field("COVERART", "", cover = true),
        ))
        assertEquals(listOf("COVERART", "ARTIST", "CUSTOM", "TITLE"), ordered.map { it.key })
    }

    @Test
    fun `genre edit does not write loaded title or artist to file or library`() {
        val title = field("TITLE", "  Embedded title  ")
        val artist = field("ARTIST", "Embedded artist")
        val genre = field("GENRE", "Pop").copy(value = TextFieldValue(" Rock "))
        val changes = changedMetadataFields(listOf(title, artist, genre))

        assertEquals(listOf("-metadata", "genre=Rock"), metadataTagArguments(changes, isOgg = false))
        assertNull(metadataLibraryValue(changes, "TITLE"))
        assertNull(metadataLibraryValue(changes, "ARTIST"))
    }

    @Test
    fun `cover save ignores fallback values and cursor movement`() {
        val title = field("TITLE", "Title supplied by library")
        val movedCursor = title.copy(value = title.value.copy(selection = TextRange(1)))
        val changes = changedMetadataFields(
            listOf(movedCursor, field("EXPORTED", "N-Zik"), field("COVERART", "", cover = true)),
        )

        assertTrue(changes.isEmpty())
        assertNull(metadataLibraryValue(changes, "TITLE"))
    }

    @Test
    fun `explicit title stays explicit after a real title edit`() {
        val title = field("TITLE", "Embedded title").copy(value = TextFieldValue("  New title  "))
        val changes = changedMetadataFields(listOf(title, field("ARTIST", "Embedded artist")))
        val newTitle = requireNotNull(metadataLibraryValue(changes, "TITLE"))

        assertEquals("New title", newTitle)
        assertEquals(
            "$MODIFIED_PREFIX${EXPLICIT_PREFIX}Library title",
            renamedSongTitle("${EXPLICIT_PREFIX}Old title", "Library title"),
        )
        assertEquals(
            "$MODIFIED_PREFIX${EXPLICIT_PREFIX}New title",
            renamedSongTitle("$MODIFIED_PREFIX${EXPLICIT_PREFIX}Library title", newTitle),
        )
        assertEquals("${MODIFIED_PREFIX}New title", renamedSongTitle("Library title", newTitle))
        assertNull(metadataLibraryValue(changes, "ARTIST"))
    }

    @Test
    fun `ordinary renames preserve a deliberate clear and cannot create one from file title text`() {
        val cleared = renamedSongTitle("e:Old title", "First rename", explicitChoice = false)
        val editedAgain = renamedSongTitle(cleared, "Second rename")
        val prefix = MODIFIED_PREFIX + EXPLICIT_CLEAR_PREFIX

        assertEquals(prefix + "First rename", cleared)
        assertEquals(prefix + "Second rename", editedAgain)
        assertEquals("Second rename", cleanPrefix(editedAgain))
        assertEquals(MODIFIED_PREFIX + "Ordinary rename", renamedSongTitle("modified:Legacy rename", "Ordinary rename"))
        val legacyLiteral = "modified:explicit-clear:Literal title"
        assertEquals("explicit-clear:Literal title", cleanPrefix(legacyLiteral))
        assertFalse(legacyLiteral.hasExplicitClearPrefix())
        assertEquals("modified:Second rename", renamedSongTitle(legacyLiteral, "Second rename"))
        val literal = renamedSongTitle("Unmarked", "explicit-clear:explicit-clear:Literal title")
        assertEquals("modified:explicit-clear:explicit-clear:Literal title", literal)
        assertEquals("explicit-clear:explicit-clear:Literal title", cleanPrefix(literal))
        assertEquals(legacyLiteral, renamedSongTitle("Unmarked", prefix + "Literal title"))
        assertEquals("modified:Literal title", renamedSongTitle("Unmarked", "e:Literal title"))
    }

    @Test
    fun `blank changed tags clear the original Ogg keys and leave absent artist updates`() {
        val year = field("DATE", "2020", rawId = "YEAR").copy(value = TextFieldValue(""))
        val artist = field("ARTIST", "Embedded artist").copy(value = TextFieldValue(" "))
        val changes = changedMetadataFields(listOf(year, artist))

        assertEquals(
            listOf("-metadata", "YEAR=", "-metadata:s:a", "YEAR=", "-metadata", "artist=", "-metadata:s:a", "artist="),
            metadataTagArguments(changes, isOgg = true),
        )
        assertNull(metadataLibraryValue(changes, "ARTIST"))
    }

    @Test
    fun `completed write can only publish to its captured song profile and generation`() {
        val request = request()
        assertTrue(request.matches(true, 7, "local:123", "profile-one"))
        assertFalse(request.matches(true, 8, "local:123", "profile-one"))
        assertFalse(request.matches(true, 7, "local:456", "profile-one"))
        assertFalse(request.matches(true, 7, "local:123", "profile-two"))
        assertFalse(request.matches(false, 7, "local:123", "profile-one"))
    }

    @Test
    fun `dialog cancellation cannot delete a temporary file already owned by writing worker`() {
        val file = Files.createTempFile("metadata-write", ".mp3").toFile().apply { writeText("complete edited audio") }
        try {
            val store = PendingMetadataWriteStore()
            store.put(PendingMetadataWrite(request(), file, mockk<Uri>()))
            val worker = requireNotNull(store.take())
            store.discard()
            assertTrue(worker.file.exists())
            assertTrue(worker.file.readText() == "complete edited audio")
        } finally { file.delete() }
    }

    @Test
    fun `permission cancellation deletes the pending file not yet transferred to worker`() {
        val file = Files.createTempFile("metadata-pending", ".mp3").toFile()
        val store = PendingMetadataWriteStore()
        store.put(PendingMetadataWrite(request(), file, mockk<Uri>()))
        store.discard()
        assertFalse(file.exists())
        assertFalse(store.hasPending())
    }
}
