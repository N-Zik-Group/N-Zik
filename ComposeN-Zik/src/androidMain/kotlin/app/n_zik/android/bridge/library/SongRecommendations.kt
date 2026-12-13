package app.n_zik.android.bridge.library

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

import app.n_zik.android.enums.BuiltInPlaylist
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube

/** One song the phone's smart shuffle inserted in its Songs tab, at [position] of the tab's list. */
internal data class RecommendedSong(val position: Int, val song: Song)

/** What the phone's Songs tab shows of its smart shuffle (contract §10.1, since 1.12.0): the tab's [filter] (`null` when the tab has no wire twin) and its recommended songs, in insertion order. */
internal data class SongRecommendationsState(
    val filter: SongFilter?,
    val items: List<RecommendedSong>,
) {
    companion object {
        /** Smart shuffle off, or the Songs tab not shown: nothing recommended. */
        val EMPTY = SongRecommendationsState(filter = null, items = emptyList())
    }
}

/** Shares the Songs tab positions with Bridge while their browse session is current. */
internal object SongRecommendations {
    private val _state = MutableStateFlow(SongRecommendationsState.EMPTY)
    val state: StateFlow<SongRecommendationsState> = _state.asStateFlow()
    private var owner: Any? = null
    private var generation: Long? = null

    @Volatile
    var changeListener: (() -> Unit)? = null

    /** A backgrounded screen may not have observed the new session yet. */
    @Synchronized
    fun current(): SongRecommendationsState =
        if (generation == Innertube.browseSessionGeneration.value) state.value else SongRecommendationsState.EMPTY

    /** Returns a cleanup action scoped to this publication, even for identical successive lists. */
    @Synchronized
    fun publish(
        tab: BuiltInPlaylist,
        positions: Map<Song, Int>,
        session: Long = Innertube.browseSessionGeneration.value,
    ): () -> Unit {
        if (session != Innertube.browseSessionGeneration.value) return {}
        val token = Any()
        owner = token
        generation = session
        set(SongRecommendationsState(filterOf(tab), positions.map { (song, position) -> RecommendedSong(position, song) }))
        return { synchronized(this) { if (owner === token) clear() } }
    }

    @Synchronized
    fun clear() {
        owner = null
        generation = null
        set(SongRecommendationsState.EMPTY)
    }

    private fun set(value: SongRecommendationsState) {
        val previous = _state.value
        _state.value = value
        if (previous != value) changeListener?.invoke()
    }

    /** The wire `filter` of a phone tab (contract §10.1 `/library/songs`); `null` for the phone's "On device" tab, which the bridge does not expose as a chip of its own. */
    fun filterOf(tab: BuiltInPlaylist): SongFilter? = when (tab) {
        BuiltInPlaylist.All -> SongFilter.ALL
        BuiltInPlaylist.Favorites -> SongFilter.LIKED
        BuiltInPlaylist.Offline -> SongFilter.OFFLINE
        BuiltInPlaylist.Downloaded -> SongFilter.DOWNLOADED
        BuiltInPlaylist.Top -> SongFilter.TOP
        BuiltInPlaylist.Disliked -> SongFilter.DISLIKED
        BuiltInPlaylist.OnDevice -> null
    }
}
