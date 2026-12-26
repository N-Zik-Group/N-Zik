package app.n_zik.android.feature.player.components.lyrics.fetching

import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.kugou.KuGou

class KuGouLookupTest {
    private val songs =
        listOf(
            105L to "late",
            99L to "first",
            101L to "second",
            100L to "exact",
            100L to "exact",
            94L to "outside",
            102L to "first",
            103L to "late",
        )

    @Test
    fun `equal duration gaps preserve input order and stop on the first hit`() =
        runTest {
            val calls = mutableListOf<String>()
            val hit =
                KuGou.findCandidate(100, songs, { hash ->
                    calls += hash
                    hash.takeIf { it == "second" }
                }) { error("unexpected keyword fallback") }
            assertEquals("second", hit)
            assertEquals(listOf("exact", "first", "second"), calls)
        }

    @Test
    fun `each lookup probes unique hashes then falls back once`() =
        runTest {
            repeat(2) {
                val calls = mutableListOf<String>()
                val hit =
                    KuGou.findCandidate<String>(100, songs, { hash ->
                        calls += hash
                        null
                    }) {
                        calls += "keyword"
                        "fallback"
                    }
                assertEquals("fallback", hit)
                assertEquals(listOf("exact", "first", "second", "late", "keyword"), calls)
            }
        }

    @Test
    fun `cancellation stops even when the previous probe finishes normally`() =
        runTest {
            val calls = mutableListOf<String>()
            launch {
                KuGou.findCandidate<String>(100, songs, { hash ->
                    calls += hash
                    cancel()
                    null
                }) { error("unexpected keyword fallback") }
            }.join()
            assertEquals(listOf("exact"), calls)
        }
}
