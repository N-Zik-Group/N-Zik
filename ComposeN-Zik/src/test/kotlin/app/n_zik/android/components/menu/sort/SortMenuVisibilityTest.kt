package app.n_zik.android.components.menu.sort

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SortMenuVisibilityTest {
    @Test
    fun `active hidden criterion remains selected without showing other hidden criteria`() {
        val options = mapOf("title" to 1, "artist" to 2, "playTime" to 3)
        assertEquals(
            listOf(3, 1),
            visibleSortMenuOptions(options, options.keys.toList(), listOf("playTime", "artist"), setOf("title"), "playTime"),
        )
    }

    @Test
    fun `unavailable criteria cannot be returned even when marked active`() {
        val options = mapOf("title" to 1, "artist" to 2)
        assertEquals(
            listOf(1),
            visibleSortMenuOptions(options, options.keys.toList(), listOf("removed"), emptySet(), "removed"),
        )
    }
}
