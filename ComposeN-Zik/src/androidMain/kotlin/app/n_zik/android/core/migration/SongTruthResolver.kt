package app.n_zik.android.core.migration

import kotlinx.coroutines.delay
import timber.log.Timber

import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.artistPage
import app.n_zik.innertube.requests.searchPage
import app.n_zik.innertube.utils.from

/** Resolves an artist from a confirmed song when the primary artist search yields no result. */
internal interface SongTruthResolver {

    /** Propagates network failures so the sweep can retry the group on the next launch. */
    suspend fun resolveSongs(groupName: String, row: Artist, songs: List<Song>): ResolvedArtist?
}

/** Uses the first song-search page and verifies the byline against its artist page. */
internal class InnertubeSongTruthResolver : SongTruthResolver {

    override suspend fun resolveSongs(groupName: String, row: Artist, songs: List<Song>): ResolvedArtist? {
        Timber.tag(SameNameArtistDedup.TAG).d(
            "group '%s' row %s: proving with %d song(s) %s",
            groupName, row.id, songs.size,
            if (songs.isEmpty()) "(none)" else songs.joinToString { it.cleanTitle() },
        )
        for (song in songs) {
            val candidate = candidateFromSong(groupName, song)
            if (candidate != null) {
                Timber.tag(SameNameArtistDedup.TAG).d(
                    "row %s: candidate %s from song %s",
                    row.id, candidate.browseId, song.id,
                )
                return candidate
            }
        }
        return null
    }

    private suspend fun candidateFromSong(groupName: String, song: Song): ResolvedArtist? {
        val title = song.cleanTitle()
        val query = if (title.contains(groupName, ignoreCase = true)) title else "$title $groupName"
        delay((1000L..5000L).random())
        Timber.tag(SameNameArtistDedup.TAG).d(
            "group '%s' song %s ('%s'): searching '%s'",
            groupName, song.id, title, query,
        )
        val page = Innertube.searchPage<Innertube.SongItem>(
            query = query,
            params = Innertube.SearchFilter.Song.value,
        ) { Innertube.SongItem.from(it) } ?: return null
        if (!page.isSuccess) {
            // A failed page (network error) propagates: the group is then
            // skipped WITHOUT being remembered and retried on the next launch.
            Timber.tag(SameNameArtistDedup.TAG).d(
                "group '%s' song %s: search failed (network) — the group is aborted (retried next launch, not remembered)",
                groupName, song.id,
            )
            page.getOrThrow() // throws the actual network exception
        }
        val items = page.getOrThrow()?.items.orEmpty()
        Timber.tag(SameNameArtistDedup.TAG).d(
            "group '%s' song %s: %d search result(s)",
            groupName, song.id, items.size,
        )
        val match = pickConfirmedSong(song, items) ?: run {
            Timber.tag(SameNameArtistDedup.TAG).d(
                "group '%s' song %s ('%s'): no same-song match among the results (exact title + image, or video id), no candidate",
                groupName, song.id, title,
            )
            return null
        }
        val browseId = bylineBrowseId(match, groupName) ?: run {
            Timber.tag(SameNameArtistDedup.TAG).d(
                "group '%s' song %s: confirmed but the byline has no entry named '%s', no candidate",
                groupName, song.id, groupName,
            )
            return null
        }
        delay((1000L..5000L).random())
        val artistPageResult = Innertube.artistPage(browseId) ?: return null
        if (!artistPageResult.isSuccess) {
            Timber.tag(SameNameArtistDedup.TAG).d(
                "group '%s' song %s: artist page '%s' fetch failed (network) — the group is aborted (retried next launch, not remembered)",
                groupName, song.id, browseId,
            )
            artistPageResult.getOrThrow() // throws the actual network exception
        }
        val artistPage = artistPageResult.getOrThrow()
        if (!artistPageMatchesGroup(artistPage.name, groupName)) {
            Timber.tag(SameNameArtistDedup.TAG).d(
                "artist page '%s' for song %s is not the group '%s', no candidate",
                artistPage.name, song.id, groupName,
            )
            return null
        }
        return ResolvedArtist(
            browseId = browseId,
            name = artistPage.name,
            thumbnailUrl = artistPage.thumbnail?.url,
        )
    }
}
