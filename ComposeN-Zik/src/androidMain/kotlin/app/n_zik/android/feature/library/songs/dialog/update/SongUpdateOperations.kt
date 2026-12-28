package app.n_zik.android.feature.library.songs.dialog.update

import kotlin.coroutines.coroutineContext

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.data.database.writes.ArtistMappingReconcile
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.metadata.modifiedTitleMarker
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.data.migration.NameConvergence
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.asSong
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.media.isGenericReleaseChannel
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playback.song

/** The ticked checkboxes of [UpdateSongDialog], decoupled from the Compose item list so the update logic stays testable without composition. */
internal data class SongUpdateSelection(
    val title: Boolean = false,
    val authors: Boolean = false,
    val thumbnail: Boolean = false,
    val playtime: Boolean = false,
    val cache: Boolean = false,
    val favorite: Boolean = false,
    val offlineDownload: Boolean = false
) {
    /** A YTM fetch is needed when any fetched-field checkbox is ticked. */
    val needsFetch: Boolean get() = title || authors || thumbnail

    /** Whether any action is requested at all (all boxes unticked = no-op). */
    val isAnySelected: Boolean get() = title || authors || thumbnail || playtime || cache || favorite || offlineDownload
}

/** Applies non-blank provider metadata while preserving explicit title decisions and play count. */
internal fun applySongUpdate(
    storedRow: Song,
    fetchedSong: Song?,
    selection: SongUpdateSelection
): Song {
    var updated = storedRow
    val fetched = fetchedSong
    if( fetched != null ) {
        updated = updated.copy(
            title = if (selection.title && hasUsableSongUpdateTitle(fetched.title)) {
                if (storedRow.title.modifiedTitleMarker().isNullOrEmpty()) fetched.title
                else renamedSongTitle(storedRow.title, cleanPrefix(fetched.title))
            } else storedRow.title,
            artistsText = if( selection.authors ) mergeFetchedArtistsText( storedRow.id, storedRow.artistsText, fetched.artistsText ) else storedRow.artistsText,
            thumbnailUrl = if( selection.thumbnail ) fetched.thumbnailUrl?.takeUnless { it.isBlank() } ?: storedRow.thumbnailUrl else storedRow.thumbnailUrl
        )
    }
    if( selection.playtime ) {
        updated = updated.copy( totalPlayTimeMs = 0L )
    }
    if (selection.favorite) {
        updated = updated.copy(likedAt = null)
    }
    // Song.copy omits playCount, which this update must preserve.
    if( updated !== storedRow ) {
        updated.playCount = storedRow.playCount
    }
    return updated
}

/** Prefixes are metadata flags, not a usable provider title. */
internal fun hasUsableSongUpdateTitle(title: String?): Boolean =
    title != null && cleanPrefix(title).isNotBlank()

/** An empty author list from a video fetch means missing data, so preserve stored artists. */
internal fun mergeFetchedArtistsText(
    songId: String,
    storedArtistsText: String?,
    fetchedArtistsText: String?
): String? {
    val usableFetchedText = fetchedArtistsText?.takeUnless(::isGenericReleaseChannel)
    if (usableFetchedText.isNullOrBlank() && !storedArtistsText.isNullOrBlank()) {
        Timber.tag( "Database" ).d(
            "update keep stored artistsText song=%s value=%s (blank fetch)",
            songId, storedArtistsText
        )
        return storedArtistsText
    }
    return usableFetchedText ?: storedArtistsText
}

/** Reset artist links only when requested and backed by a complete provider list. */
internal fun shouldReconcileAuthors(
    authorsChecked: Boolean,
    parsedNames: List<String>,
    authors: List<Innertube.Info<NavigationEndpoint.Endpoint.Browse>>?
): Boolean =
    authorsChecked &&
        ArtistMappingReconcile.isCompleteAuthorList( parsedNames, authors )

/** Re-reads the stored row in the transaction because the dialog may pass a partial playback snapshot. */
internal suspend fun runSongUpdateCore(
    binder: PlayerServiceModern.Binder?,
    entry: Song,
    selection: SongUpdateSelection,
    requestProfile: String = getActiveProfile(appContext()),
    progress: SongUpdateProgress = SongUpdateProgress(),
) : Boolean {
    val context = appContext()
    if (getActiveProfile(context) != requestProfile) return progress.profileChanged()
    val downloadOwner = if (selection.offlineDownload && !entry.isLocal) {
        ProfileDownloadCommands.capture(context) ?: return progress.profileChanged()
    } else null
    if (selection.cache && binder == null) {
        Timber.tag("Database").w("Cache reset unavailable: playback service is not connected")
        progress.issues += SongUpdateIssue.CACHE_UNAVAILABLE
        return false
    }
    Timber.tag("Database").d(
        "update start song=%s fetch=%b playtime=%b cache=%b favoriteReset=%b",
        entry.id, selection.needsFetch, selection.playtime, selection.cache, selection.favorite
    )

    // Fetch gate: only touch YTM when a fetch checkbox is ticked.
    val videoId = entry.id.takeIf { YOUTUBE_VIDEO_ID.matches(it) }
    val providerItem: Innertube.SongItem? = if (selection.needsFetch && videoId != null) {
        fetchSongUpdateItem(videoId, progress)
    } else null
    val fetchedItem = if (videoId != null) {
        withVideoAuthorFallback(videoId, providerItem, selection.authors, onFailure = { progress.issues += it })
    } else providerItem
    val fetchedSong = fetchedItem?.asSong
    if (selection.needsFetch) {
        progress.checkFetchedFields(selection, fetchedSong)
        Timber.tag("Database").d(
            "update fetch song=%s ok=%b title=%s",
            entry.id, fetchedItem != null, fetchedSong?.title
        )
    }

    // Resolve artist rows in the commit so a user override cannot be restored
    // from a stale pre-transaction snapshot.
    val parsedEntries = if( selection.authors && fetchedItem != null ) {
        ArtistMappingReconcile.parseAuthorEntries( fetchedItem.authors )
    } else {
        emptyList()
    }
    if (selection.authors && !fetchedSong?.artistsText.isNullOrBlank() &&
        !shouldReconcileAuthors(true, parsedEntries.map { it.first }, fetchedItem?.authors)
    ) {
        progress.issues += SongUpdateIssue.INCOMPLETE_ARTISTS
    }
    if (getActiveProfile(context) != requestProfile) return progress.profileChanged()

    progress.failureIssue = SongUpdateIssue.STORAGE
    val committedSong = awaitSongUpdateCommit {
        if (getActiveProfile(context) != requestProfile) return@awaitSongUpdateCommit null
        var previousThumbnail: String? = null
        var committedRow: Song? = null
        transaction {
            // Re-read the stored row before writing: the entry may be a 5-field
            // MediaItem snapshot, so out-of-snapshot fields come from the DB.
            val storedRow = songTable.findByIdDirect( entry.id ) ?: entry
            previousThumbnail = storedRow.thumbnailUrl
            val updatedRow = applySongUpdate( storedRow, fetchedSong, selection )
            songTable.insertIgnore(storedRow)
            songTable.updateReplace( updatedRow )
            committedRow = updatedRow
            Timber.tag("Database").d(
                "update applied song=%s title=%b artistsText=%b thumbnail=%b playtimeReset=%b cacheWiped=%b favoriteReset=%b",
                entry.id,
                updatedRow.title != storedRow.title,
                updatedRow.artistsText != storedRow.artistsText,
                updatedRow.thumbnailUrl != storedRow.thumbnailUrl,
                selection.playtime,
                selection.cache,
                selection.favorite
            )

            if( shouldReconcileAuthors( selection.authors, parsedEntries.map { it.first }, fetchedItem?.authors ) ) {
                val linkedIds = songArtistMapTable.findArtistsOfDirect(entry.id).map { it.id }.toSet()
                val artists = parsedEntries.mapNotNull { (name, browseId) ->
                    if (browseId == null) return@mapNotNull null
                    val existing = artistTable.findByIdDirect(browseId)
                    if (existing != null && browseId in linkedIds && existing.name?.startsWith(MODIFIED_PREFIX, true) == true) {
                        // A song author edit also renames its linked artist. Undo that
                        // override or the next playback would reapply the custom name.
                        NameConvergence.propagateRename(this, browseId, existing.name.orEmpty(), name)
                        existing.copy(name = name)
                    } else {
                        existing ?: Artist(id = browseId, name = name)
                    }
                }
                val dropped = reconcileArtistLinks( entry.id, artists )
                Timber.tag("Database").d(
                    "update RECONCILE song=%s dropped=%d latestList=%d artists",
                    entry.id, dropped, parsedEntries.size
                )
            }

            // Expire related artist, album and lyrics data only after a successful metadata fetch.
            // Skipped or failed fetches leave the related data's freshness unchanged.
            if( fetchedItem != null ) {
                val ttlArtistIds = songArtistMapTable.findArtistsOfDirect( entry.id ).map { it.id }
                ttlArtistIds.forEach { artistTable.resetFetchTtl( it ) }
                // A song can be mapped to several albums: reset every mapped
                // album's TTL, not just one arbitrary row.
                val ttlAlbums = songAlbumMapTable.findAlbumsOfDirect( entry.id )
                    .filter { !it.id.isNullOrBlank() }
                ttlAlbums.forEach { albumTable.resetFetchTtl( it.id ) }
                val lyricsTtlRows = lyricsTable.resetFetchTtlBySongId( entry.id )
                Timber.tag( "Database" ).d(
                    "update TTL reset song=%s artists=%d album=%d lyricsRows=%d",
                    entry.id, ttlArtistIds.size, ttlAlbums.size, lyricsTtlRows
                )
            }
        }
        // Count successful requested actions only after Room commits, even if values were already original.
        progress.anyCompleted = selection.hasCommittedUpdate(fetchedSong)
        // Files and caches cannot roll back with Room; remove them only after commit.
        if (getActiveProfile(context) != requestProfile) return@awaitSongUpdateCommit null
        if (selection.cache) {
            progress.failureIssue = SongUpdateIssue.CACHE_CLEAR
            binder?.cache?.removeResource(entry.id)
            progress.anyCompleted = true
            WaveformExtractor.deleteWaveformOrThrow(context, entry.id)
        }
        if (downloadOwner != null) {
            if (downloadOwner != ProfileDownloadCommands.capture(context)) return@awaitSongUpdateCommit null
            // Use the download manager to synchronize its file, index and observed state.
            // Shared Format metadata still describes the source after either storage action.
            progress.failureIssue = SongUpdateIssue.DOWNLOAD_REMOVE
            downloadOwner.sendRemove(context, entry.id).getOrThrow()
            progress.anyCompleted = true
        }
        if (selection.thumbnail && !fetchedSong?.thumbnailUrl.isNullOrBlank()) {
            progress.failureIssue = SongUpdateIssue.COVER_RESET
            SongUpdateCoverReset.reset(context, entry.id, previousThumbnail, requestProfile, fetchedSong?.thumbnailUrl)
        }
        committedRow
    }
    if (committedSong == null || getActiveProfile(context) != requestProfile) return progress.profileChanged()
    val refreshedFields = selection.copy(
        title = selection.title && hasUsableSongUpdateTitle(fetchedSong?.title),
        authors = selection.authors && !fetchedSong?.artistsText.isNullOrBlank(),
        thumbnail = selection.thumbnail && !fetchedSong?.thumbnailUrl.isNullOrBlank(),
    )
    if (refreshedFields.needsFetch) {
        progress.failureIssue = SongUpdateIssue.PLAYBACK_REFRESH
        SongUpdatePlaybackRefresh.publish(binder, committedSong, refreshedFields, requestProfile)
        if (refreshedFields.thumbnail) binder?.refreshArtworkWidgets(committedSong.id)
    }
    return progress.issues.isEmpty()
}

private suspend fun fetchSongUpdateItem(
    videoId: String,
    progress: SongUpdateProgress,
): Innertube.SongItem? =
    try {
        val result = Innertube.song(videoId)
        val failure = result?.exceptionOrNull()
        if (failure != null) {
            progress.issues += classifySongUpdateFetchFailure(failure)
            null
        } else {
            result?.getOrNull()?.let { item ->
                if (item.key == videoId) item else {
                    progress.issues += SongUpdateIssue.WRONG_SONG
                    null
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        progress.issues += classifySongUpdateFetchFailure(error)
        null
    }

private fun SongUpdateProgress.checkFetchedFields(selection: SongUpdateSelection, fetchedSong: Song?) {
    if (fetchedSong == null) {
        if (issues.isEmpty()) issues += SongUpdateIssue.METADATA_UNAVAILABLE
        return
    }
    if (selection.title && !hasUsableSongUpdateTitle(fetchedSong.title)) issues += SongUpdateIssue.MISSING_TITLE
    if (selection.authors && fetchedSong.artistsText.isNullOrBlank()) issues += SongUpdateIssue.MISSING_ARTISTS
    if (selection.thumbnail && fetchedSong.thumbnailUrl.isNullOrBlank()) issues += SongUpdateIssue.MISSING_COVER
}

private fun SongUpdateSelection.hasCommittedUpdate(fetchedSong: Song?): Boolean =
    playtime || favorite ||
        (title && hasUsableSongUpdateTitle(fetchedSong?.title)) ||
        (authors && !fetchedSong?.artistsText.isNullOrBlank()) ||
        (thumbnail && !fetchedSong?.thumbnailUrl.isNullOrBlank())

private val YOUTUBE_VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")

/** The single song « Update » action (player menu + song menu): [runSongUpdateCore] followed by its own done toast. */
internal suspend fun runSongUpdate(
    binder: PlayerServiceModern.Binder?,
    entry: Song,
    selection: SongUpdateSelection,
    requestProfile: String = getActiveProfile(appContext())
) {
    showSongUpdateReport(runSongUpdateReport(binder, entry, selection, requestProfile))
}

/** The non-local targets of a batch run - local songs carry no YTM id. */
internal fun remoteTargets( targets: List<Song> ): List<Song> = targets.filterNot( Song::isLocal )

/** Updates songs sequentially with a shared rate limit and one batch summary. */
internal suspend fun runSongUpdateBatch(
    binder: PlayerServiceModern.Binder?,
    targets: List<Song>,
    selection: SongUpdateSelection,
    requestProfile: String = getActiveProfile(appContext()),
    fetchGapMs: ( ) -> Long = { (1000L..5000L).random() },
    stop: Deferred<Unit> = CompletableDeferred(),
    onProgress: suspend ( done: Int, total: Int ) -> Unit
): Int {
    val songsToUpdate = remoteTargets( targets )
    Timber.tag("Database").d(
        "update batch start count=%d fetch=%b",
        songsToUpdate.size, selection.needsFetch
    )
    if( songsToUpdate.isEmpty() ) {
        Timber.tag("Database").d( "update batch done processed=0" )
        return 0
    }
    val reports = mutableListOf<SongUpdateReport>()
    songsToUpdate.forEachIndexed { index, entry ->
        if( coroutineContext[ Job ]?.isActive == false ) {
            Timber.tag("Database").d( "update batch cancelled processed=%d of %d", index, songsToUpdate.size )
            return index
        }
        // Random 1-5 s gap between YTM fetches.
        if (index > 0 && selection.needsFetch && !stop.isCompleted) {
            withTimeoutOrNull(fetchGapMs()) { stop.await() }
        }
        if (stop.isCompleted) {
            showStoppedSongUpdateBatchReport(reports, songsToUpdate.size)
            return index
        }
        reports += runSongUpdateReport(binder, entry, selection, requestProfile)
        onProgress( index + 1, songsToUpdate.size )
    }
    Timber.tag("Database").d( "update batch done processed=%d", songsToUpdate.size )
    if (coroutineContext[Job]?.isActive != false) {
        if (stop.isCompleted) showStoppedSongUpdateBatchReport(reports, songsToUpdate.size)
        else showSongUpdateBatchReport(reports)
    }
    return songsToUpdate.size
}
