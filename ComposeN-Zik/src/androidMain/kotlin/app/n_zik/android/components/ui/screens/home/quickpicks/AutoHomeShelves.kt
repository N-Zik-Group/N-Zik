package app.n_zik.android.components.ui.screens.home.quickpicks

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

import app.n_zik.android.EXPLICIT_PREFIX
import app.n_zik.android.PINNED_PREFIX
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.components.dialog.settings.buildSectionDefs
import app.n_zik.android.components.settings.accounts.isYouTubeLoggedIn
import app.n_zik.android.components.ui.screens.home.eligibleTopSongs
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.isPodcastBrowseId
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.core.rewind.RewindPlaylists.rewindDisplayName
import app.n_zik.android.enums.Countries
import app.n_zik.android.enums.DurationInMinutes
import app.n_zik.android.enums.MaxTopPlaylistItems
import app.n_zik.android.repository.QuickPicksRepository
import app.n_zik.android.utils.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.utils.MaxTopPlaylistItemsKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.excludeSongsWithDurationLimitKey
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.quickPicksSectionOrderKey
import app.n_zik.android.utils.selectedCountryCodeKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.requests.HomePage
import app.n_zik.innertube.requests.chartsPageComplete
import app.n_zik.innertube.requests.discoverPage
import app.n_zik.innertube.requests.relatedPage

internal data class AutoHomeRail(val title: String, val cards: List<HomeShortcut>)

internal data class AutoHomePages(
    val home: HomePage? = null,
    val discover: Innertube.DiscoverPage? = null,
    val charts: Innertube.ChartsPage? = null,
    val related: Innertube.RelatedPage? = null,
) {
    fun rails(
        id: String,
        title: String,
        parental: Boolean,
        followed: Set<String> = emptySet(),
    ): List<AutoHomeRail> {
        fun cards(items: List<Innertube.Item?>) = items.mapNotNull { it?.autoCard(parental) }
        fun rail(label: String, rows: List<HomeShortcut>) = autoRail(label, rows, parental)
        if (id == "generic_ytm_sections") {
            return home?.genericShelves()?.sections.orEmpty().mapNotNull { rail(it.title, cards(it.items)) }
        }
        val rows = when (id) {
            "charts" -> cards(charts?.playlists.orEmpty() + charts?.songs.orEmpty() + charts?.artists.orEmpty())
            "new_albums" -> cards(discover?.newReleaseAlbums.orEmpty())
            "new_albums_artists" -> cards(discover?.newReleaseAlbums.orEmpty().filter {
                it.authors?.firstOrNull()?.name?.let(followed::contains) == true
            })
            "similar_artists" -> cards(related?.artists.orEmpty())
            "related_albums" -> cards(related?.albums.orEmpty())
            "moods" -> home?.chips.orEmpty().mapNotNull { it.endpoint?.moodCard(it.title) }
            "moods_genres" -> discover?.moods.orEmpty().sortedBy { it.title }.mapNotNull { it.endpoint.moodCard(it.title) }
            else -> {
                val shelf = youtubeShelves[id] ?: return emptyList()
                cards(home?.sections.orEmpty().filter { shelf.matchesTitle(it.title) }.flatMap { it.items })
            }
        }
        return listOfNotNull(rail(title, rows))
    }
}

private fun autoRail(title: String, rows: List<HomeShortcut>, parental: Boolean): AutoHomeRail? {
    val cards = rows.filter {
        it.title.isNotBlank() && allowedTitle(it.title, parental) &&
            (!parental || !it.title.startsWith(EXPLICIT_PREFIX, true))
    }.distinctBy { it.key }
    return if (title.isBlank() || cards.isEmpty()) null else AutoHomeRail(title, cards)
}

internal fun Innertube.Item.autoCard(parental: Boolean): HomeShortcut? {
    val id = shelfKey()?.takeIf(String::isNotBlank) ?: return null
    val type = when (this) {
        is Innertube.AlbumItem -> "album"
        is Innertube.ArtistItem -> "artist"
        is Innertube.PlaylistItem -> if (isPodcastBrowseId(id)) "podcast" else "youtubePlaylist"
        is Innertube.SongItem -> if (parental && explicit) return null else "track"
        is Innertube.VideoItem -> if (parental && explicit) return null else "track"
    }
    return HomeShortcut(type, id, title.orEmpty(), thumbnail?.url)
}

private fun NavigationEndpoint.Endpoint.Browse.moodCard(title: String): HomeShortcut? {
    val id = browseId?.takeIf { it.isNotBlank() && '?' !in it } ?: return null
    return HomeShortcut("mood", "$id?${Uri.encode(params.orEmpty())}", title)
}

private data class PageOwner(
    val profile: String,
    val account: HomeAccountIdentity,
    val generation: Long,
    val country: Countries,
    val source: QuickPicksRepository.Source,
)

private fun Context.pageOwner(): PageOwner {
    val prefs = preferences
    return PageOwner(
        getActiveProfile(this), currentHomeAccountIdentity(), Innertube.browseSessionGeneration.value,
        prefs.getEnum(selectedCountryCodeKey, Countries.ZZ),
        QuickPicksRepository.source(this),
    )
}

private class CachedPages(val owner: PageOwner, val pages: AutoHomePages) {
    val timestamp = SystemClock.elapsedRealtime()
}

internal fun AutoHomePages.preferPublished(newer: AutoHomePages?) = if (newer == null) this else AutoHomePages(
    newer.home ?: home, newer.discover ?: discover, newer.charts ?: charts, newer.related ?: related,
)

internal fun HomePage?.needsAutoRetry() = this?.isComplete != true

internal fun HomePage?.recoverAutoHome(update: HomePage?): HomePage? = when {
    update == null -> this
    this == null || isComplete -> update
    else -> mergeHomeFeed(this, update)
}

private val pageLock = Mutex()
private val publicationLock = Any()
@Volatile private var cachedPages: CachedPages? = null

internal fun publishAutoHomePages(context: Context, country: Countries, pages: AutoHomePages) {
    val owner = context.pageOwner()
    synchronized(publicationLock) {
        if (owner.country == country) cachedPages = CachedPages(owner, pages)
    }
}

private suspend fun <T> boundedShelf(name: String, request: suspend () -> T?): T? =
    withTimeoutOrNull(3_000L) {
        try {
            request()
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            Timber.tag("AutoHomeShelves").w("Unavailable %s (%s)", name, error.javaClass.simpleName)
            null
        }
    }

private suspend fun Context.fetchPages(owner: PageOwner, enabled: Set<String>): AutoHomePages = pageLock.withLock {
    fun current() = NetworkQualityHelper.isNetworkConnected(this) && owner == pageOwner()
    if (!current()) return@withLock AutoHomePages()
    val previous = cachedPages
    val old = previous?.takeIf {
        it.owner == owner && SystemClock.elapsedRealtime() - it.timestamp in 0L until 60_000L
    }?.pages ?: AutoHomePages()
    val pages = coroutineScope {
        val home = async {
            if (!old.home.needsAutoRetry() || enabled.none { it in youtubeShelves || it == "moods" || it == "generic_ytm_sections" }) {
                return@async old.home
            }
            var partial: HomePage? = null
            val fetched = boundedShelf("Home") {
                val login = owner.account.useLoginForBrowse && isYouTubeLoggedIn()
                YtMusic.getHomePage(setLogin = login, onProgress = {
                    if (!current()) throw CancellationException("Home access changed")
                    partial = it
                }).getOrThrow()
            } ?: partial
            old.home.recoverAutoHome(fetched)
        }
        val charts = async {
            old.charts ?: if ("charts" in enabled) boundedShelf("charts") {
                Innertube.chartsPageComplete(owner.country.name).getOrThrow()
            } else null
        }
        val discover = async {
            old.discover ?: if (enabled.any { it in discoverIds }) boundedShelf("discover") {
                Innertube.discoverPage().getOrThrow()
            } else null
        }
        val related = async {
            old.related ?: if ("similar_artists" in enabled || "related_albums" in enabled) boundedShelf("related") {
                val source = owner.source
                val history = QuickPicksRepository.previousHistory(source).ifEmpty {
                    source.select(source.history(Database).first(), emptyList())
                }
                if (!current()) return@boundedShelf null
                val login = owner.account.useLoginForBrowse && isYouTubeLoggedIn()
                Innertube.relatedPage(QuickPicksRepository.relatedSeed(history), setLogin = login)?.getOrThrow()
            } else null
        }
        AutoHomePages(home.await()?.availableShelves(), discover.await(), charts.await(), related.await())
    }
    if (!current()) return@withLock AutoHomePages()
    synchronized(publicationLock) {
        val latest = cachedPages
        if (latest !== previous) {
            pages.preferPublished(latest?.takeIf { it.owner == owner }?.pages)
        } else {
            if (pages != old) cachedPages = CachedPages(owner, pages)
            pages
        }
    }
}

private val discoverIds = setOf("new_albums", "new_albums_artists", "moods_genres")
private val localIds = setOf("my_top", "rewind")
private val separateIds = setOf("tips", "quick_access", "history")

private suspend fun Context.topCards(parental: Boolean): List<HomeShortcut> {
    val limit = preferences.getEnum(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`)
        .toInt(preferences.getInt(MaxTopPlaylistItemsCustomValueKey, 10))
    val songs = Database.eventTable.findSongsMostPlayedBetween(from = 0L).first()
    val duration = preferences.getEnum(excludeSongsWithDurationLimitKey, DurationInMinutes.Disabled)
    return QuickPicksRepository.availableSongs(this, songs)
        .eligibleTopSongs(limit, duration, parental)
        .map { it.asShortcut() }
}

private suspend fun Context.rewindCards(): List<HomeShortcut> {
    val visibility = RewindPlaylists.visibility(this)
    if (!visibility.enabled) return emptyList()
    return Database.playlistTable.sortPreviewsByName().first().mapNotNull { (playlist, count) ->
        val name = playlist.name
        if (count < 1 || playlist.isYoutubePlaylist || name.startsWith(PINNED_PREFIX, true) ||
            !RewindPlaylists.isRewind(name) || !visibility.visibleInLibrary(name)
        ) return@mapNotNull null
        HomeShortcut("rewindPlaylist", playlist.id.toString(), rewindDisplayName(name))
    }
}

internal suspend fun autoHomeShelves(context: Context): Map<String, List<AutoHomeRail>> = withContext(NzikDispatchers.DATA) {
    context.awaitLibraryReady()
    val localized = ContextCompat.getContextForLanguage(context)
    val owner = context.pageOwner()
    if (Database.FILE_NAME != Database.fileNameForProfile(owner.profile)) return@withContext emptyMap()
    val prefs = context.preferences
    val defs = buildSectionDefs()
    val enabled = homeSectionOrder(prefs.getString(quickPicksSectionOrderKey, null).orEmpty()).filter { id ->
        id !in separateIds && defs[id]?.let { prefs.getBoolean(it.preferenceKey, it.defaultValue) } == true
    }
    val remote = async {
        if (enabled.all { it in localIds }) AutoHomePages() else context.fetchPages(owner, enabled.toSet())
    }
    val top = async {
        if ("my_top" in enabled) boundedShelf("top") { context.topCards(owner.source.parentalControl) }.orEmpty() else emptyList()
    }
    val rewind = async {
        if ("rewind" in enabled) boundedShelf("rewind") { localized.rewindCards() }.orEmpty() else emptyList()
    }
    val artists = async {
        if ("new_albums_artists" in enabled && NetworkQualityHelper.isNetworkConnected(context)) {
            boundedShelf("artists") {
                Database.artistTable.sortFollowingByName().first().mapNotNull { it.name }.toSet()
            }.orEmpty()
        } else emptySet()
    }
    val pages = remote.await()
    val followed = artists.await()
    val topCards = top.await()
    val rewindCards = rewind.await()
    if (context.pageOwner() != owner) return@withContext emptyMap()
    val online = NetworkQualityHelper.isNetworkConnected(context)
    val parental = owner.source.parentalControl
    buildMap {
        for (id in enabled) {
            if (!online && id !in localIds) continue
            val title = localized.getString(defs.getValue(id).labelRes)
            val rails = when (id) {
                "my_top" -> listOfNotNull(autoRail(title, topCards, parental))
                "rewind" -> listOfNotNull(autoRail(title, rewindCards, parental))
                else -> pages.rails(id, title, parental, followed)
            }
            if (rails.isNotEmpty()) put(id, rails)
        }
    }
}
