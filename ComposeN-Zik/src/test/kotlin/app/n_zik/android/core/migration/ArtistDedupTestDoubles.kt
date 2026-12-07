package app.n_zik.android.core.migration

import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song

internal object ArtistDedupTestDoubles {
    /** Resolver answering from a fixed table; [calls] records the search count. */
    class FakeResolver(
        private val results: Map<String, ResolvedArtist?>,
        private val failures: Set<String> = emptySet(),
    ) : ArtistSearchResolver {
        var calls = 0

        override suspend fun searchArtist(name: String): ResolvedArtist? {
            calls++
            if (name in failures) throw IllegalStateException("simulated network failure")
            return results[name]
        }
    }

    /** In-memory [SkipStore] for tests; [memory] is inspectable after a run. */
    class FakeSkipStore(
        initial: Map<String, RememberedComposition> = emptyMap(),
    ) : SkipStore {
        val memory = initial.toMutableMap()

        override fun rememberedComposition(groupName: String): RememberedComposition? = memory[groupName]

        override fun remember(groupName: String, composition: RememberedComposition?) {
            if (composition == null) memory.remove(groupName) else memory[groupName] = composition
        }
    }

    class FakeSongTruthResolver(
        private val candidates: Map<String, ResolvedArtist?>,
        private val failures: Set<String> = emptySet(),
    ) : SongTruthResolver {
        val calls = mutableListOf<String>()
        val requestedSongs = mutableMapOf<String, List<String>>()

        override suspend fun resolveSongs(groupName: String, row: Artist, songs: List<Song>): ResolvedArtist? {
            calls.add(row.id)
            requestedSongs[row.id] = songs.map { it.id }
            if (row.id in failures) throw IllegalStateException("simulated network failure")
            return candidates[row.id]
        }
    }
}
