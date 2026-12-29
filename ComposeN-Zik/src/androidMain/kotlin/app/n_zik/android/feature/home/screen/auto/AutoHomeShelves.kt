package app.n_zik.android.feature.home.screen.auto

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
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
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.recommendations.HomeAccountIdentity
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.data.recommendations.currentHomeAccountIdentity
import app.n_zik.android.data.recommendations.eligibleTopSongs
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.data.settings.excludeSongsWithDurationLimitKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.quickPicksSectionOrderKey
import app.n_zik.android.data.settings.selectedCountryCodeKey
import app.n_zik.android.enums.Countries
import app.n_zik.android.feature.home.screen.activity.allowedTitle
import app.n_zik.android.feature.home.screen.activity.asShortcut
import app.n_zik.android.feature.home.screen.feed.sections.homeSectionOrder
import app.n_zik.android.feature.home.screen.feed.state.HomeFeedState
import app.n_zik.android.feature.home.screen.feed.state.mergeHomeFeed
import app.n_zik.android.feature.home.screen.feed.state.shelfKey
import app.n_zik.android.feature.home.screen.online.availableShelves
import app.n_zik.android.feature.home.screen.online.genericShelves
import app.n_zik.android.feature.home.screen.online.youtubeShelves
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.feature.settings.dialog.home.buildSectionDefs
import app.n_zik.android.integration.youtubelogin.isYouTubeLoggedIn
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.discovery.HomePage
import app.n_zik.innertube.requests.discovery.chartsPageComplete
import app.n_zik.innertube.requests.discovery.discoverPage
import app.n_zik.innertube.requests.discovery.relatedPage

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

private class Shelf<T : Any>(
    private val value: T? = null,
    private val timestamp: Long = 0,
    private val phone: T? = null,
) {
    fun fresh(now: Long): T? = value?.takeIf { now - timestamp in 0L until 60_000L }

    fun publish(update: T?, now: Long): Shelf<T> = when (update) {
        null, phone -> this
        value -> Shelf(value, timestamp, update)
        else -> Shelf(update, now, update)
    }

    fun fetched(start: Shelf<T>, update: T?, now: Long): Shelf<T> =
        if (update == null || start.timestamp != timestamp || start.value !== value) this
        else Shelf(update, now, phone)
}

internal class AutoPageCache private constructor(
    private val home: Shelf<HomePage>,
    private val discover: Shelf<Innertube.DiscoverPage>,
    private val charts: Shelf<Innertube.ChartsPage>,
    private val related: Shelf<Innertube.RelatedPage>,
) {
    constructor() : this(Shelf(), Shelf(), Shelf(), Shelf())

    fun fresh(now: Long) = AutoHomePages(
        home.fresh(now), discover.fresh(now), charts.fresh(now), related.fresh(now),
    )

    fun publish(pages: AutoHomePages, now: Long) = AutoPageCache(
        home.publish(pages.home, now), discover.publish(pages.discover, now),
        charts.publish(pages.charts, now), related.publish(pages.related, now),
    )

    fun fetched(start: AutoPageCache, pages: AutoHomePages, now: Long) = AutoPageCache(
        home.fetched(start.home, pages.home, now), discover.fetched(start.discover, pages.discover, now),
        charts.fetched(start.charts, pages.charts, now), related.fetched(start.related, pages.related, now),
    )
}

private class CachedPages(val owner: PageOwner, val cache: AutoPageCache)

internal fun HomePage?.needsAutoRetry() = this?.isComplete != true

internal fun HomePage?.recoverAutoHome(update: HomePage?): HomePage? = when {
    update == null -> this
    this == null || isComplete -> update
    else -> mergeHomeFeed(this, update)
}

private val pageLock = Mutex()
private val publicationLock = Any()
@Volatile private var cachedPages: CachedPages? = null

@UnstableApi
internal fun publishAutoHomePages(context: Context, state: HomeFeedState, pages: AutoHomePages) {
    synchronized(publicationLock) {
        val owner = context.pageOwner()
        if (!state.isCurrentAccount() || owner.country != state.selectedCountryCode || owner.source != state.source) return
        val cache = cachedPages?.takeIf { it.owner == owner }?.cache ?: AutoPageCache()
        cachedPages = CachedPages(owner, cache.publish(pages, SystemClock.elapsedRealtime()))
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
    val start = previous?.takeIf { it.owner == owner }?.cache ?: AutoPageCache()
    val old = start.fresh(SystemClock.elapsedRealtime())
    val pages = coroutineScope {
        val home = async { fetchAutoHome(owner, old, enabled, ::current) }
        val charts = async {
            if (old.charts == null && "charts" in enabled) boundedShelf("charts") {
                Innertube.chartsPageComplete(owner.country.name).getOrThrow()
            } else null
        }
        val discover = async {
            if (old.discover == null && enabled.any { it in discoverIds }) boundedShelf("discover") {
                Innertube.discoverPage(forceRefresh = true).getOrThrow()
            } else null
        }
        val related = async { fetchAutoRelated(owner, old, enabled, ::current) }
        AutoHomePages(home.await()?.availableShelves(), discover.await(), charts.await(), related.await())
    }
    synchronized(publicationLock) {
        if (!current()) return@withLock AutoHomePages()
        val latest = cachedPages
        if (latest !== previous && latest?.owner != owner) return@withLock AutoHomePages()
        val now = SystemClock.elapsedRealtime()
        val cache = latest?.takeIf { it.owner == owner }?.cache ?: start
        val updated = cache.fetched(start, pages, now)
        cachedPages = CachedPages(owner, updated)
        // Keep shelves admitted at request start if they expired while another shelf loaded.
        updated.fresh(now).withPrevious(old)
    }
}

private fun AutoHomePages.withPrevious(old: AutoHomePages) = AutoHomePages(
    home ?: old.home,
    discover ?: old.discover,
    charts ?: old.charts,
    related ?: old.related,
)

private suspend fun fetchAutoHome(
    owner: PageOwner,
    old: AutoHomePages,
    enabled: Set<String>,
    current: () -> Boolean,
): HomePage? {
    if (!old.home.needsAutoRetry() || enabled.none { it in youtubeShelves || it == "moods" || it == "generic_ytm_sections" }) {
        return null
    }
    var partial: HomePage? = null
    val fetched = boundedShelf("Home") {
        val login = owner.account.useLoginForBrowse && isYouTubeLoggedIn()
        YtMusic.getHomePage(setLogin = login, onProgress = {
            if (!current()) throw CancellationException("Home access changed")
            partial = it
        }).getOrThrow()
    } ?: partial ?: return null
    return old.home.recoverAutoHome(fetched)
}

private suspend fun fetchAutoRelated(
    owner: PageOwner,
    old: AutoHomePages,
    enabled: Set<String>,
    current: () -> Boolean,
): Innertube.RelatedPage? {
    return if (old.related == null && ("similar_artists" in enabled || "related_albums" in enabled)) boundedShelf("related") {
        val source = owner.source
        val history = QuickPicksRepository.previousHistory(source).ifEmpty {
            source.select(source.history(Database).first(), emptyList())
        }
        if (!current()) return@boundedShelf null
        val login = owner.account.useLoginForBrowse && isYouTubeLoggedIn()
        Innertube.relatedPage(QuickPicksRepository.relatedSeed(history), setLogin = login)?.getOrThrow()
    } else null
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
        followedArtistsForAuto(context, enabled)
    }
    val pages = remote.await()
    val followed = artists.await()
    val topCards = top.await()
    val rewindCards = rewind.await()
    if (context.pageOwner() != owner) return@withContext emptyMap()
    val online = NetworkQualityHelper.isNetworkConnected(context)
    val parental = owner.source.parentalControl
    pages.autoRails(enabled, online, parental, followed, topCards, rewindCards) { id ->
        localized.getString(defs.getValue(id).labelRes)
    }
}

private suspend fun followedArtistsForAuto(context: Context, enabled: List<String>): Set<String> {
    return if ("new_albums_artists" in enabled && NetworkQualityHelper.isNetworkConnected(context)) {
        boundedShelf("artists") {
            Database.artistTable.sortFollowingByName().first().mapNotNull { it.name }.toSet()
        }.orEmpty()
    } else emptySet()
}

private fun AutoHomePages.autoRails(
    enabled: List<String>,
    online: Boolean,
    parental: Boolean,
    followed: Set<String>,
    topCards: List<HomeShortcut>,
    rewindCards: List<HomeShortcut>,
    titleFor: (String) -> String,
): Map<String, List<AutoHomeRail>> = buildMap {
    for (id in enabled) {
        if (!online && id !in localIds) continue
        val title = titleFor(id)
        val rails = when (id) {
            "my_top" -> listOfNotNull(autoRail(title, topCards, parental))
            "rewind" -> listOfNotNull(autoRail(title, rewindCards, parental))
            else -> rails(id, title, parental, followed)
        }
        if (rails.isNotEmpty()) put(id, rails)
    }
}
