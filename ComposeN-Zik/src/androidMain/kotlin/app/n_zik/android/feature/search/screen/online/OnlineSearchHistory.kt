package app.n_zik.android.feature.search.screen.online

import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.data.settings.preferences
import android.content.Context
import androidx.compose.runtime.MutableState

internal fun recordOnlineSearchQuery(
    context: Context,
    history: MutableState<List<String>>,
    isHistoryPaused: Boolean,
    input: String,
) {
    val query = input.trim()
    if( query.isEmpty() || isHistoryPaused ) return
    history.value = SearchHistoryStore.record( context.preferences, SearchHistoryStore.PAGE_ONLINE, query )
}
