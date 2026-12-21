package app.n_zik.android.core.media

import java.io.IOException
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.library.LibraryContinuationPage
import app.n_zik.innertube.requests.library.LibraryPage

class ProviderPaginationTest {
    private val first = mockk<Innertube.AlbumItem>()
    private val initial = Result.success<LibraryPage?>(LibraryPage(listOf(first), "A"))

    @Test
    fun `missing library pages cannot authorize a partial sync`() = runBlocking {
        assertTrue(Result.success<LibraryPage?>(null).completed().isFailure)
        assertTrue(initial.completed { Result.success(null) }.isFailure)
        val offline = IOException("Disconnected")
        assertSame(offline, initial.completed { Result.failure(offline) }.exceptionOrNull())
    }

    @Test
    fun `a cycle fails before requesting a page twice`() = runBlocking {
        val requested = mutableListOf<String>()
        val result = initial.completed { token ->
            requested += token
            check(requested.size <= 2)
            Result.success(LibraryContinuationPage(emptyList(), if (token == "A") "B" else "A"))
        }
        assertTrue(result.isFailure)
        assertEquals(listOf("A", "B"), requested)
    }

    @Test
    fun `complete library preserves order through an empty intermediate page`() = runBlocking {
        val last = mockk<Innertube.AlbumItem>()
        val result = initial.completed { token ->
            Result.success(
                when (token) {
                    "A" -> LibraryContinuationPage(emptyList(), "B")
                    "B" -> LibraryContinuationPage(listOf(last), null)
                    else -> error("Unexpected continuation")
                }
            )
        }.getOrThrow()
        assertEquals(listOf(first, last), result.items)
        assertNull(result.continuation)
    }
}
