package app.n_zik.android.feature.home.screen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HomeCollectionOrderTest {
    @Test
    fun `dragging by key keeps the original destination index in either direction`() {
        val entries = listOf("a", "b", "c")
        assertEquals(listOf("b", "c", "a"), entries.moveCollectionItem("a", "c") { it })
        assertEquals(listOf("c", "a", "b"), entries.moveCollectionItem("c", "a") { it })
        assertEquals(entries, entries.moveCollectionItem("b", "b") { it })
        assertNull(entries.moveCollectionItem("missing", "a") { it })
        assertNull(entries.moveCollectionItem("a", "missing") { it })
        assertEquals(listOf("a", "b", "c"), entries)
    }
}
