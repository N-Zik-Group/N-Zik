package app.n_zik.android.data.migration

import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.models.Artist
import app.n_zik.android.data.database.tables.AlbumTable
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.tables.SongAlbumMapTable
import app.n_zik.android.data.database.tables.SongArtistMapTable
import app.n_zik.android.data.database.tables.SongTable
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Convergence of the denormalized artist-name copies, re-run on every app launch (offline).
 *
 * The artist's name lives in the [Artist] row (source of truth, id = browse id) AND in
 * denormalized copies that are never joined: [app.n_zik.android.models.Song.artistsText]
 * (Home Songs list) and [app.n_zik.android.models.Album.authorsText] (album page).
 * After a rename (artist page, song/album author edit, dedup pin/merge) the copies stay
 * stale until the next playback reconcile. This converges them in both directions,
 * always by id/links — never by guessing:
 *
 * 1. Rename on the artist page -> [propagateRename] rewrites every linked copy
 * (songs via [SongArtistMap], albums via their songs) in the same transaction.
 * 2. Song/album author edit that is a 1:1 rename (exactly one token changed, the rest
 * identical) matching exactly one linked row -> that row is renamed (`modified:`) and
 * propagated to all of its copies; 0 or 2+ candidate rows -> local `modified:` write only.
 * 3. This launch sweep rewrites the copies from the links: when EVERY name of a
 * non-custom copy is backed by a linked row (a valid browse id — whole-token, or
 * each part of a duet "A & B" with the spaced separator), the copy is wiped and
 * rewritten with the COMPLETE list of linked row names (link order, cleaned+
 * trimmed names, distinct case-insensitively) — repairs case drift, prefix
 * leaks, duets, duplicates and partial lists; a copy carrying a name without a
 * linked row is skipped, the playback reconcile repairs it later. A custom
 * `modified:` copy is never touched by the sweep.
 *
 * Safety rules (all of them in the pure functions below, so they are unit-tested):
 * - the only rename candidates are the rows LINKED to the edited entity; no global
 *   search, no similarity, no substring replace;
 * - a token is the result of [cleanPrefix] applied to the whole text AND to every
 *   token, split on `,`, trimmed; matching is whole-token, case-insensitive
 *   ("Aran" never touches "Aran One");
 * - a copy follows a rename only if its token equals the row's current name (the
 *   agreement rule) — an assumed divergence is preserved; the copy's `modified:`
 *   prefix is kept on replace;
 * - 0 or 2+ candidate rows -> no action on any row (local write only), in doubt
 *   nothing moves;
 * - no prefix is ever inserted at a token position: row names are cleaned before
 *   they are embedded in a copy, and user input is normalized with [normalizeText]
 *   — the `modified:` marker is applied once, at the head, so copies stay
 *   displayable via [cleanPrefix];
 * - no write happens when the text actually changes; the sweep is idempotent (a
 *   converged database yields zero writes), so a failed run heals itself on the
 *   next launch.
 *
 * No toast: the sweep only logs (tag `NameConvergence`) — one line per rewritten
 * copy, one line per skipped copy WITH the reason, and a final one-line summary
 * with the per-reason skip counters.
 *
 * Wired in [MainApplication] onCreate as the LAST pass of the sequential boot
 * chain (`DbCleanup` -> same-name dedup -> this sweep, one sequential coroutine),
 * so the dedup merges/pins are already in place. The sweep never mutates any link,
 * so a state left mid-way by a previous launch heals itself (idempotent).
 */
object NameConvergence {
    private const val TAG = "NameConvergence"

    /**
     * The launch pass, called from the sequential boot chain in [MainApplication]
     * (`DbCleanup` -> same-name dedup -> this sweep) — strictly AFTER the dedup
     * pass has committed its pins/merges (the chain is one sequential coroutine,
     * not concurrent).
     *
     * @return the sweep summary (the 8 counters) so the boot chain can persist it
     * (spec "Maintenance — état de l'app en un regard")
     */
    internal suspend fun runPass(): ConvergenceSummary {
        return runSweep(
            songTable = Database.songTable,
            artistTable = Database.artistTable,
            albumTable = Database.albumTable,
            songArtistMapTable = Database.songArtistMapTable,
            songAlbumMapTable = Database.songAlbumMapTable,
            unknownArtist = appContext().getString(R.string.metadata_unknown_artist),
        )
    }

    /**
     * The sweep core, parameterized by the DAOs so it can be exercised in unit tests
     * against an in-memory database.
     *
     * Rewrites the stale copies from the links, never the other way around (see the
     * class KDoc): a song copy is rewritten when every token is covered by its
     * linked rows' names; an album copy only when every song carries the same
     * non-empty set of linked names and the copy holds the same number of names.
     * Custom `modified:` copies and copies without any link are untouched.
     *
     * Every rewritten copy and every skipped copy is logged with its reason
     * (unbacked token(s) + available rows, missing links, album skip reasons),
     * followed by a one-line summary with the per-reason skip counters.
     *
     * @return the [ConvergenceSummary] of the run (the rewritten-copy count plus
     * the per-reason skip counters; zero on a converged database)
     */
    internal suspend fun runSweep(
        songTable: SongTable,
        artistTable: ArtistTable,
        albumTable: AlbumTable,
        songArtistMapTable: SongArtistMapTable,
        songAlbumMapTable: SongAlbumMapTable,
        unknownArtist: String = "Unknown Artist",
    ): ConvergenceSummary {
        // songId -> cleaned+trimmed names of its linked rows (one cached lookup
        // per row id; trimmed because the live database has row names with
//
        // trailing spaces)
        val pairs = songArtistMapTable.allPairsDirect()
        val nameCache = HashMap<String, String?>()
        suspend fun rowNames(artistIds: List<String>): List<String> =
            artistIds.mapNotNull { id ->
                nameCache.getOrPut(id) { artistTable.findByIdDirect(id)?.name }
                    ?.let { cleanPrefix(it).trim() }
                    ?.takeIf { it.isNotBlank() }
            }
        val namesBySong: Map<String, List<String>> =
            pairs.filterNot { it.songId.startsWith(LOCAL_KEY_PREFIX) || isDeviceArtistId(it.artistId) }
                .groupBy { it.songId }.mapValues { (_, links) -> rowNames(links.map { it.artistId }) }

        var changed = 0
        var unbackedSongs = 0
        var unlinkedSongs = 0
        var customSongs = 0
        var unlinkedAlbums = 0
        var inconsistentAlbums = 0
        var countMismatchAlbums = 0
        var customAlbums = 0

        // 1) Song copies
        val songs = songTable.all().first()
        for (song in songs) {
            if (song.id.startsWith(LOCAL_KEY_PREFIX)) continue
            val text = song.artistsText ?: continue
            if (text.startsWith(MODIFIED_PREFIX)) {
                customSongs++ // custom copies are untouchable
                continue
            }
            val rowNames = namesBySong[song.id].orEmpty()
            if (rowNames.isEmpty()) {
                unlinkedSongs++ // no link: nothing to converge against
                Timber.tag(TAG).d("song %s: skipped (no linked rows) - \"%s\"", song.id, text)
                continue
            }
            convergeText(text, rowNames, unknownArtist)?.let { converged ->
                songTable.updateArtists(song.id, converged)
                changed++
                Timber.tag(TAG).d("song %s: \"%s\" -> \"%s\"", song.id, text, converged)
            } ?: run {
                val uncovered = uncoveredTokens(text, rowNames)
                if (uncovered.isNotEmpty()) {
                    unbackedSongs++
                    Timber.tag(TAG).d(
                        "song %s: skipped (unbacked: %s) - \"%s\" [rows: %s]",
                        song.id,
                        uncovered.joinToString(" | "),
                        text,
                        rowNames.joinToString(", ")
                    )
                }
                // else: already converged, no write, nothing to log
            }
        }

        // 2) Album copies
        val albums = albumTable.all().first()
        val links =
            albums
                .filter { !isDeviceAlbumId(it.id) && it.authorsText?.startsWith(MODIFIED_PREFIX) == false }
                .map { it.id }
                .readInBatches(songAlbumMapTable::existingSongLinks)
                .groupBy({ it.albumId }, { it.songId })
        for (album in albums) {
            if (isDeviceAlbumId(album.id)) continue
            val text = album.authorsText ?: continue
            if (text.startsWith(MODIFIED_PREFIX)) {
                customAlbums++ // custom copies are untouchable
                continue
            }
            val albumSongs = links[album.id] ?: continue
            if (albumSongs.any { it.startsWith(LOCAL_KEY_PREFIX) }) continue
            // Compare sets but preserve the first track's credit order.
            var consistent = true
            var silentSongId: String? = null
            var sharedNames: List<String>? = null
            for (albumSongId in albumSongs) {
                val names = namesBySong[albumSongId].orEmpty()
                if (names.isEmpty()) {
                    consistent = false
                    silentSongId = albumSongId
                    break
                }
                when {
                    sharedNames == null -> sharedNames = names
                    sharedNames.toHashSet() != names.toHashSet() -> {
                        consistent = false
                        break
                    }
                }
            }
            if (!consistent) {
                if (silentSongId != null) {
                    unlinkedAlbums++
                    Timber.tag(TAG).d(
                        "album %s: skipped (song %s has no linked rows) - \"%s\"",
                        album.id, silentSongId, text
                    )
                } else {
                    inconsistentAlbums++
                    Timber.tag(TAG).d(
                        "album %s: skipped (songs disagree on linked names) - \"%s\"",
                        album.id, text
                    )
                }
                continue
            }
            val shared = sharedNames.orEmpty()
            convergeAlbumText(text, shared)?.let { converged ->
                albumTable.updateAuthors(album.id, converged)
                changed++
                Timber.tag(TAG).d("album %s: \"%s\" -> \"%s\"", album.id, text, converged)
            } ?: run {
                if (albumCountMismatch(text, shared)) {
                    countMismatchAlbums++
                    Timber.tag(TAG).d(
                        "album %s: skipped (name count %d != linked %d) - \"%s\"",
                        album.id, nameCount(text), shared.filter { it.isNotBlank() }.size, text
                    )
                }
                // else: already converged, no write, nothing to log
            }
        }

        Timber.tag(TAG).i(
            "name convergence: changed=%d | song skips: unbacked=%d, unlinked=%d, custom=%d" +
                " | album skips: unlinked=%d, inconsistent=%d, countMismatch=%d, custom=%d",
            changed, unbackedSongs, unlinkedSongs, customSongs,
            unlinkedAlbums, inconsistentAlbums, countMismatchAlbums, customAlbums
        )

        return ConvergenceSummary(
            changed = changed,
            unbackedSongs = unbackedSongs,
            unlinkedSongs = unlinkedSongs,
            customSongs = customSongs,
            unlinkedAlbums = unlinkedAlbums,
            inconsistentAlbums = inconsistentAlbums,
            countMismatchAlbums = countMismatchAlbums,
            customAlbums = customAlbums,
        )
    }

    /**
     * Propagates an artist row rename to every copy linked to the row: the songs
     * directly mapped to it, and the albums containing at least one such song.
     *
     * A copy is only rewritten when one of its tokens equals [oldName] (whole token,
     * ignoreCase — the agreement rule); all occurrences of that token become
     * [newName], the copy's `modified:` prefix is kept, and the user's token order
     * is preserved. Divergent copies (token differs from the row's old name) are
     * left alone. No write happens when the text would not actually change.
     *
     * Call it from inside a [Database.transaction]
     * block (the dialogs do, wrapped in [Database.asyncTransaction] for the
     * lock-retry), so the row rename and every copy write land in one transaction.
     *
     * Both names are [cleanPrefix]ed at entry, so a prefixed row name never reaches
     * a copy.
     */
    internal suspend fun propagateRename(
        db: Database,
        artistId: String,
        oldName: String,
        newName: String,
    ): Int {
        // Trimmed where they are cleaned: the live database has row names with
        // trailing spaces, and an untrimmed old/new would silently reach zero
//
        // copies (the agreement rule is a whole-token equality).
        val old = cleanPrefix(oldName).trim()
        val new = cleanPrefix(newName).trim()
        if (old.isBlank()) return 0
        var changed = 0
        val localArtist = isDeviceArtistId(artistId)
        for (song in db.songArtistMapTable.allSongsByDirect(artistId)) {
            if (song.id.startsWith(LOCAL_KEY_PREFIX) != localArtist) continue
            val text = song.artistsText ?: continue
            replaceToken(text, old, new)?.let { converged ->
                db.songTable.updateArtists(song.id, converged)
                changed++
            }
        }
        if (localArtist) return changed
        for (album in db.songAlbumMapTable.albumsOfArtistDirect(artistId)) {
            if (isDeviceAlbumId(album.id) != localArtist) continue
            val text = album.authorsText ?: continue
            replaceToken(text, old, new)?.let { converged ->
                db.albumTable.updateAuthors(album.id, converged)
                changed++
            }
        }
        // Diagnostics: a rename that rewrites no copy at all (divergent copies,
        // no links, or an agreement-rule mismatch) is otherwise silent.
        if (changed == 0) {
            Timber.tag(TAG).d(
                "propagateRename %s \"\"%s\"\" -> \"\"%s\"\": 0 copies rewritten (divergent or unlinked)",
                artistId, old, new
            )
        }
        return changed
    }

    /**
     * Detects a 1:1 rename between two author texts: exactly one token changed, the
     * rest identical (order preserved, case-insensitive comparison).
     *
     * Token convention: [cleanPrefix] the text, split on `,`, trim, drop blanks —
     * the same convention as the YTM `artistsText` lists.
     *
     * @param oldText the previously stored (cleaned) text
     * @param newText the text the user just entered
     * @return the (old token, new token) pair, or null when the change is not a 1:1
     * rename (tokens added/removed, reordered, or more than one token changed)
     */
    internal fun diffSingleRename(oldText: String, newText: String): Pair<String, String>? {
        val oldTokens = tokensOf(oldText)
        val newTokens = tokensOf(newText)
        if (oldTokens.size != newTokens.size) return null
        var oldToken: String? = null
        var newToken: String? = null
        for (i in oldTokens.indices) {
            if (!oldTokens[i].equals(newTokens[i], ignoreCase = true)) {
                if (oldToken != null) return null // a second token changed: not a 1:1 rename
                oldToken = oldTokens[i]
                newToken = newTokens[i]
            }
        }
        if (oldToken == null || newToken == null) return null // nothing changed
        return oldToken to newToken
    }

    internal fun convergeText(
        text: String,
        rowNames: List<String>,
        unknownArtist: String = "Unknown Artist",
    ): String? = convergeSongArtistText(text, rowNames, unknownArtist)

    internal fun uncoveredTokens(text: String, rowNames: List<String>): List<String> =
        uncoveredSongArtistTokens(text, rowNames)

    /** True when an album copy carries a different NUMBER of names than the shared row-name set: the refresh-only album rule then skips it (a name is never added or removed by the sweep), so the mismatch is the reason the copy was not converged. */
    internal fun albumCountMismatch(text: String, sharedNames: List<String>): Boolean =
        nameCount(text) != sharedNames.filter { it.isNotBlank() }.size

    /** The number of name tokens of a copy text ([tokensOf] convention). */
    internal fun nameCount(text: String): Int = tokensOf(text).size

    /**
     * The propagation rule for one copy: replaces every whole token of [text] that
     * equals [oldToken] (ignoreCase) with [newToken] CLEANED (ignoreCase match on
     * the token, [cleanPrefix] on the replacement), keeping all other tokens, the
     * user's token order, and the copy's `modified:` prefix — a prefix is never
     * inserted at a token position, the copy must stay displayable via [cleanPrefix].
     *
     * Whole-token match only: "Aran" never touches "Aran One".
     *
     * @return the rebuilt text, or null when no token matched (divergent copy — left
     * alone) or when the text would not actually change (no write)
     */
    internal fun replaceToken(text: String, oldToken: String, newToken: String): String? {
        val cleanNew = cleanPrefix(newToken)
        if (oldToken.isBlank() || cleanNew.isBlank()) return null
        val tokens = tokensOf(text)
        if (tokens.isEmpty()) return null
        var replaced = false
        val newTokens = tokens.map { token ->
            if (token.equals(oldToken, ignoreCase = true)) {
                replaced = true
                cleanNew
            } else {
                token
            }
        }
        if (!replaced) return null
        val prefix = if (text.startsWith(MODIFIED_PREFIX)) MODIFIED_PREFIX else ""
        val rebuilt = prefix + newTokens.joinToString(CONVERGENCE_SEPARATOR)
        return if (rebuilt == text) null else rebuilt
    }

    /**
     * The candidate resolution of the song/album author dialogs: the linked rows whose
     * cleaned name equals [oldToken] (whole token, ignoreCase).
     *
     * @return the single candidate row, or null when there is none (the token has no
     * linked row) or two or more (ambiguity — in doubt, nothing moves)
     */
    internal fun uniqueCandidate(linkedArtists: List<Artist>, oldToken: String): Artist? {
        val matches = linkedArtists.filter {
            // trimmed like the sweep's row names: the live database has row
            // names with trailing spaces, an untrimmed name never matches
            cleanPrefix(it.name ?: "").trim().equals(oldToken, ignoreCase = true)
        }
        return if (matches.size == 1) matches.first() else null
    }

    /**
     * The sweep rule for an album copy: [sharedNames] is the single set of cleaned
     * row names shared by every song of the album (in the order of the first song's
     * links). The album text is rewritten only when it carries the same NUMBER of
     * names as that set — a copy with fewer or more tokens would lose or gain a
     * name, so it is left alone (the sweep refreshes, it never adds).
     *
     * When the tokens are exactly the shared names (ignoreCase), each token is
     * re-cased to the row name in place and the user's token order is preserved;
     * when the names have diverged (a rename the copy never received), the shared
     * set replaces the whole list, in the order of the links.
     *
     * @return the converged authors text, or null when the name count differs or
     * the copy is already converged (no write)
     */
    internal fun convergeAlbumText(text: String, sharedNames: List<String>): String? {
        val tokens = tokensOf(text)
        if (tokens.isEmpty()) return null
        val shared = sharedNames.filter { it.isNotBlank() }
        if (shared.size != tokens.size) return null // no name added, no name lost
        val sharedCounts = countsOf(shared.map { it.lowercase() })
        if (sharedCounts == countsOf(tokens.map { it.lowercase() })) {
            // Same names modulo case: re-case in place, preserving the user's order.
            val converged = tokens.joinToString(CONVERGENCE_SEPARATOR) { token ->
                shared.first { it.equals(token, ignoreCase = true) }
            }
            return if (converged == tokens.joinToString(CONVERGENCE_SEPARATOR)) null else converged
        }
        // Divergent names (e.g. a rename the copy never received): the shared set
        // replaces the whole list, in the order of the links.
        val converged = shared.joinToString(CONVERGENCE_SEPARATOR)
        return if (converged == tokens.joinToString(CONVERGENCE_SEPARATOR)) null else converged
    }

    /**
     * Normalizes user input for a custom `modified:` write: the tokens (see
     * [tokensOf]) re-joined with `", "` — every leading or leaked prefix cleaned, a
     * single clean list. The caller applies the storage marker once, at the head:
     * a prefix is never embedded at a token position.
     */
    internal fun normalizeText(text: String): String =
        tokensOf(text).joinToString(CONVERGENCE_SEPARATOR)

    /** Case-insensitive frequency map (multiset), for the album sweep's set equality. */
    private fun countsOf(values: List<String>): Map<String, Int> = values.groupBy { it }.mapValues { it.value.size }
}

/**
 * The sweep summary: the number of rewritten copies plus the per-reason skip
 * counters (the same 8 numbers the one-line summary log reports). Returned by
 * [NameConvergence.runSweep] so the boot chain can persist the last successful
 * run (spec "Maintenance — état de l'app en un regard").
 */
data class ConvergenceSummary(
    val changed: Int,
    val unbackedSongs: Int,
    val unlinkedSongs: Int,
    val customSongs: Int,
    val unlinkedAlbums: Int,
    val inconsistentAlbums: Int,
    val countMismatchAlbums: Int,
    val customAlbums: Int,
) {

    /** The found-but-uncorrected items (the per-reason skips the sweep reported in detail). */
    val totalSkipped: Int
        get() = unbackedSongs + unlinkedSongs + customSongs +
            unlinkedAlbums + inconsistentAlbums + countMismatchAlbums + customAlbums
}
