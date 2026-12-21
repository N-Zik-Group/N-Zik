package app.n_zik.android.database

import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import app.n_zik.android.data.database.state.SongLikeState
import app.n_zik.android.data.database.tables.SongTable

internal class LikeStateChunkHarness(ids: List<String>) {
    val ids: List<String> = ids
    val calls = mutableListOf<List<String>>()
    val states = MutableStateFlow(
        ids.map { id -> SongLikeState(songId = id, likeState = null) }
    )
    val songTable: SongTable = mockk()

    init {
        coEvery { songTable.getLikeStatesForSongs(any()) } answers {
            val chunk = firstArg<List<String>>()
            calls += chunk
            val chunkSet = chunk.toHashSet()
            states.map { all -> all.filter { it.songId in chunkSet } }
        }
    }
}
