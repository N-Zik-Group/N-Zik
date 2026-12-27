package app.n_zik.android.feature.library.albums.menu

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.R
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.actions.navigateToMenuEntity
import app.n_zik.android.feature.library.songs.menu.unlinkedTrackMenuArtistNames
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.songs.components.artistMenuIdentity
import app.n_zik.android.feature.library.songs.components.isEditedArtistId
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.models.Artist
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.splitArtistNames
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

internal fun List<Innertube.Info<NavigationEndpoint.Endpoint.Browse>>?.toAlbumCreditArtists(): List<Artist> =
    orEmpty().mapNotNull { author ->
        val endpoint = author.endpoint ?: return@mapNotNull null
        val browseId = endpoint.browseId?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val name = author.name?.takeIf(String::isNotBlank) ?: return@mapNotNull null
        val pageType = endpoint.browseEndpointContextSupportedConfigs?.browseEndpointContextMusicConfig?.pageType
        val isArtistCredit = pageType == "MUSIC_PAGE_TYPE_ARTIST" ||
            (pageType == null || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL") && browseId.startsWith("UC")
        if (!isArtistCredit) {
            return@mapNotNull null
        }
        Artist(browseId, name)
    }.distinctBy(Artist::id)

internal fun selectAlbumMenuArtists(
    storedCredits: String?,
    headerArtists: List<Artist>,
    knownArtists: List<Artist>,
    previousId: (String) -> String?,
): List<Artist> {
    val onlineArtists = knownArtists.filterNot { isDeviceArtistId(it.id) }
    val hasEditedCredits = storedCredits?.startsWith(MODIFIED_PREFIX, ignoreCase = true) == true
    if (!hasEditedCredits && headerArtists.isNotEmpty()) {
        val byId = onlineArtists.asReversed().associateBy(Artist::id)
        val edits = onlineArtists.filter { isEditedArtistId(it.id) }
            .groupBy { artistMenuIdentity(it.id, previousId) }
        return headerArtists.map { artist ->
            val manualArtist = edits[artistMenuIdentity(artist.id, previousId)]?.singleOrNull()
            manualArtist ?: byId[artist.id] ?: artist
        }.distinctBy { artistMenuIdentity(it.id, previousId) }
    }

    val names = cleanPrefix(storedCredits.orEmpty()).splitArtistNames()
    if (names.isEmpty() || onlineArtists.isEmpty()) return emptyList()
    val byName = onlineArtists.groupByTo(sortedMapOf(String.CASE_INSENSITIVE_ORDER)) {
        cleanPrefix(it.name.orEmpty()).trim()
    }
    return names.mapNotNull { name ->
        val matches = byName[name].orEmpty()
        matches.singleOrNull { isEditedArtistId(it.id) } ?: matches.singleOrNull()
    }.distinctBy { artistMenuIdentity(it.id, previousId) }
}

internal fun albumMenuArtistFallbackNames(
    storedCredits: String?,
    headerArtists: List<Artist>,
    linkedArtists: List<Artist>,
): List<String> {
    val sourceCredits = headerArtists.takeUnless {
        storedCredits?.startsWith(MODIFIED_PREFIX, ignoreCase = true) == true
    }.orEmpty()
    val coveredNames = (linkedArtists + sourceCredits).flatMap { artist ->
        cleanPrefix(artist.name.orEmpty()).splitArtistNames()
    }
    return unlinkedTrackMenuArtistNames(storedCredits.splitArtistNames(), coveredNames).map(::cleanPrefix)
}

@Composable
internal fun rememberAlbumMenuArtists(
    storedCredits: String?,
    headerArtists: List<Artist>?,
    preferences: SharedPreferences,
): State<List<Artist>> = key(storedCredits, headerArtists, preferences) {
    produceState(selectAlbumMenuArtists(storedCredits, headerArtists.orEmpty(), emptyList()) { null }) {
        if (headerArtists == null && storedCredits?.startsWith(MODIFIED_PREFIX, ignoreCase = true) != true) return@produceState
        value = withContext(NzikDispatchers.DATA) {
            resolveAlbumCreditArtists(storedCredits, headerArtists.orEmpty(), preferences)
        }
    }
}

// SQLite NOCASE folds only ASCII letters.
private fun String.sqliteNameKey() =
    buildString {
        for (char in this@sqliteNameKey) append(if (char in 'A'..'Z') char.lowercaseChar() else char)
    }

internal suspend fun resolveAlbumCreditArtists(
    storedCredits: String?,
    headerArtists: List<Artist>,
    preferences: SharedPreferences,
): List<Artist> {
    val names = (cleanPrefix(storedCredits.orEmpty()).splitArtistNames() +
        headerArtists.mapNotNull(Artist::name)).distinct()
    val table = Database.artistTable
    val byId = headerArtists.map(Artist::id).readInBatches(table::findByIdsDirect).associateBy(Artist::id)
    val variants = names.flatMap { listOf(it, "$MODIFIED_PREFIX$it") }
    val byName =
        variants
            .distinctBy(String::sqliteNameKey)
            .readInBatches(table::findByNamesDirect)
            .groupBy { it.name.orEmpty().sqliteNameKey() }
    val knownArtists =
        buildList {
            headerArtists.mapNotNullTo(this) { byId[it.id] }
            variants.forEach { addAll(byName[it.sqliteNameKey()].orEmpty()) }
        }.distinctBy(Artist::id)
    return selectAlbumMenuArtists(storedCredits, headerArtists, knownArtists) { id ->
        preferences.getString("old_browse_id_$id", null)
    }
}

/** Recheck manually replaced browse IDs before following an immediately available credit. */
internal fun navigateToAlbumMenuArtist(
    artist: Artist,
    storedCredits: String?,
    headerArtists: List<Artist>,
    preferences: SharedPreferences,
    menuState: MenuState,
    navController: NavController,
    scope: CoroutineScope,
) {
    val menuKey = menuState.transitionKey
    scope.launch {
        val resolved = withContext(NzikDispatchers.DATA) {
            val artists = resolveAlbumCreditArtists(storedCredits, headerArtists, preferences)
            selectRefreshedAlbumMenuArtist(artist.id, artists) { id ->
                preferences.getString("old_browse_id_$id", null)
            }
        }
        if (!menuState.isCurrentMenu(menuKey)) return@launch
        if (resolved == null) {
            Toaster.e(R.string.artist_lookup_failed)
        } else {
            navigateToMenuEntity(navController, menuState, NavRoutes.artist, resolved.id)
        }
    }
}

internal fun selectRefreshedAlbumMenuArtist(
    selectedId: String,
    currentArtists: List<Artist>,
    previousId: (String) -> String?,
): Artist? = currentArtists.singleOrNull { it.id == selectedId }
    ?: currentArtists.singleOrNull {
        artistMenuIdentity(it.id, previousId) == artistMenuIdentity(selectedId, previousId)
    }
