package app.n_zik.android.feature.library.songs.menu

import androidx.compose.runtime.Composable
import androidx.media3.common.MediaItem
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.feature.library.songs.components.artistMenuIdentity
import app.n_zik.android.feature.library.songs.components.isEditedArtistId
import app.n_zik.android.data.database.mappings.trackBrowseIdOrigin
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.models.Artist
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.media.ARTIST_LINKED_NAMES_EXTRA
import app.n_zik.android.core.media.alignInfosToDisplayOrder
import app.n_zik.android.core.media.artistLinksWithStoredFallback
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.core.media.readMediaItemArtistLinks
import app.n_zik.android.core.media.usableTrackArtistName

@Composable
internal fun rememberTrackMenuArtists(
    source: MediaItem?,
    song: Song,
    storedArtists: List<Artist>,
): List<Info> {
    if (song.isLocal) return deviceTrackMenuArtists(storedArtists)
    val stored = storedArtists.map { Info(it.id, it.name) }
    val previousId = { id: String -> trackBrowseIdOrigin(song.id, id) }
    val links = (source?.artistLinksWithStoredFallback(stored, previousId) ?: stored)
        .groupBy { artistMenuIdentity(it.id, previousId) }
        .values.map { equivalent -> equivalent.firstOrNull { isEditedArtistId(it.id) } ?: equivalent.first() }
    if (links.isEmpty()) return links

    val extras = source?.mediaMetadata?.extras ?: return links
    val displayNames = extras.getStringArrayList("artistNames").orEmpty()
    val sourceLinks = readMediaItemArtistLinks(
        extras.getStringArrayList("artistIds").orEmpty(),
        displayNames,
        extras.getStringArrayList(ARTIST_LINKED_NAMES_EXTRA),
    ).entries
    return alignInfosToDisplayOrder(
        mergeTrackMenuArtistCredits(links, sourceLinks, displayNames),
        song.cleanArtistsText(),
    )
}

internal fun deviceTrackMenuArtists(storedArtists: List<Artist>): List<Info> =
    storedArtists.filter { isDeviceArtistId(it.id) && localTrackTag(it.name) != null }.distinctBy(Artist::id).map { Info(it.id, it.name) }

internal fun mergeTrackMenuArtistCredits(
    resolvedLinks: List<Info>,
    sourceLinks: List<Info>,
    sourceNames: List<String>,
): List<Info> {
    val linkedNames = (resolvedLinks + sourceLinks).mapNotNull(Info::name)
    val unlinkedCredits = unlinkedTrackMenuArtistNames(sourceNames, linkedNames)
    return resolvedLinks + unlinkedCredits.map { Info("", it) }
}

internal fun unlinkedTrackMenuArtistNames(
    names: List<String>,
    linkedNames: List<String> = emptyList(),
): List<String> {
    val linkedKeys = linkedNames.mapTo(HashSet()) { cleanPrefix(it).trim().lowercase() }
    return names.mapNotNull { name ->
        usableTrackArtistName(name)?.lowercase()?.let { key -> key to name }
    }.distinctBy { (key, _) -> key }
        .filterNot { (key, _) -> key in linkedKeys }
        .map { (_, name) -> name }
}
