package app.n_zik.android.feature.player.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairedOutputScanTest {
    @Test
    fun onlyReadDevicesWhenAnOutputAndPermissionArePresent() {
        var requests = 0
        val read = {
            requests++
            setOf("speaker")
        }
        assertTrue(matchPairedOutputs(emptySet(), { error("no Bluetooth output") }, read) { it }.isEmpty())
        assertTrue(matchPairedOutputs(setOf("speaker"), { false }, read) { it }.isEmpty())
        assertEquals(0, requests)
    }

    @Test
    fun oneReadKeepsTheFirstMatchAndDoesNotInspectUnneededDevices() {
        var requests = 0
        val names = listOf(null, "unrelated", "headset", "headset", "car", "unread")
        val reads = mutableListOf<Int>()
        val matched = matchPairedOutputs(setOf("headset", "car"), { true }, {
            requests++
            names.indices.toSet()
        }) {
            reads.add(it)
            names[it]
        }
        assertEquals(mapOf("headset" to 2, "car" to 4), matched)
        assertEquals(1, requests)
        assertEquals(listOf(0, 1, 2, 3, 4), reads)
    }

    @Test
    fun revokedPermissionDiscardsAnyPartialResult() {
        val matched = matchPairedOutputs(setOf("speaker", "car"), { true }, { linkedSetOf(1, 2) }) {
            if (it == 2) throw SecurityException("permission revoked")
            "speaker"
        }
        assertTrue(matched.isEmpty())
    }
}
