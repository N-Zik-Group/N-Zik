package app.n_zik.android.feature.search.components.paging

import androidx.compose.runtime.mutableStateOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import app.n_zik.android.feature.search.screen.online.isCurrentSuggestion
import app.n_zik.innertube.Innertube

class SearchRequestStateTest {
    @Test
    fun `edits and clearing the input invalidate previous suggestion actions`() {
        val actions = mutableListOf<String>()
        for (current in listOf("jazz", "", "ja")) {
            if (isCurrentSuggestion("ja", current)) actions += current
        }
        assertEquals(listOf("ja"), actions)
    }

    @Test
    fun `reconnecting after a successful retry does not force the next page`() {
        val page = mutableStateOf(Innertube.ItemsPage<Innertube.SongItem>(emptyList(), "one"))
        val state = ItemsPageLoadState(false, page, ItemsPageContinuationState())
        assertFalse(state.consumeContinuationRetry())
        state.continuationRetry++
        assertTrue(state.consumeContinuationRetry())
        page.value = page.value.copy(continuation = "two")
        assertFalse(state.consumeContinuationRetry())
        state.continuationRetry++
        assertTrue(state.consumeContinuationRetry())
    }
}
