package app.n_zik.android.feature.home.screen.shortcuts

import java.util.concurrent.atomic.AtomicLong

import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.integration.widgets.refreshHomeWidgets
import app.n_zik.android.feature.home.screen.activity.HomeActivityData
import app.n_zik.android.feature.home.screen.activity.allowedTitle
import app.n_zik.android.feature.home.screen.activity.asShortcut
import app.n_zik.android.feature.home.screen.activity.homeActivityFlow
import app.n_zik.android.feature.home.screen.activity.homeShortcuts
import app.n_zik.android.feature.home.screen.feed.state.currentHomeAccountIdentity
import app.n_zik.android.feature.home.screen.loading.HomeAccountIdentity
import app.n_zik.android.components.ui.screens.home.shortcuts.HOME_SHORTCUTS_KEY
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.QUICK_ACCESS_SIZE
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.decodeShortcuts
import app.n_zik.android.components.ui.screens.home.shortcuts.shortcutDestinations

internal fun Context.builtInShortcuts() = shortcutDestinations.map { (type, label) ->
    HomeShortcut(type, "", getString(label))
}

internal fun HomeActivityData.selection(
    config: ShortcutConfig,
    destinations: List<HomeShortcut>,
    suggestions: List<HomeShortcut>,
    online: Boolean,
    parental: Boolean,
    manualRevision: Int = 0,
    replaced: Set<String> = emptySet(),
    previous: Set<String> = emptySet(),
    owner: String? = null,
): List<HomeShortcut> {
    val automatic = homeShortcuts(this, suggestions, online, parental)
    val top = destinations.filter { it.type == "top" }
    return config.resolve(
        automatic + top, automatic + library + pinnedSongs + destinations, parental, manualRevision,
        destinations, replaced, previous, owner,
    )
}

private data class Suggestions(
    val profile: String,
    val account: HomeAccountIdentity,
    val items: List<HomeShortcut>,
    val manualRevision: Int,
    val replaced: Set<String>,
    val previous: Set<String>,
)

@Volatile private var homeSuggestionsSnapshot: Suggestions? = null
private val contentRevision = AtomicLong()

internal val widgetContentRevision: Long get() = contentRevision.get()

internal fun invalidateWidgetSelection() {
    contentRevision.incrementAndGet()
}

internal fun publishHomeShortcuts(
    context: Context,
    profile: String,
    suggestions: List<HomeShortcut>,
    manualRevision: Int,
    replaced: Set<String>,
    previous: Set<String>,
    account: HomeAccountIdentity,
) {
    if (profile != getActiveProfile(context) || account != currentHomeAccountIdentity()) return
    homeSuggestionsSnapshot = Suggestions(profile, account, suggestions, manualRevision, replaced, previous)
    invalidateWidgetSelection()
    refreshHomeWidgets(context)
}

private fun snapshotFor(profile: String, account: HomeAccountIdentity): Suggestions? =
    homeSuggestionsSnapshot?.takeIf { it.profile == profile && it.account == account }

internal fun suggestionsFor(profile: String): List<HomeShortcut> =
    snapshotFor(profile, currentHomeAccountIdentity())?.items.orEmpty()

private data class WidgetOwner(
    val profile: ProfileStorageIdentity,
    val account: HomeAccountIdentity,
    val language: String,
    val paused: Boolean,
    val parental: Boolean,
    val online: Boolean,
    val config: String,
    val revision: Long,
)

private data class WidgetSelection(
    val owner: WidgetOwner,
    val timestamp: Long,
    val automatic: List<HomeShortcut>,
    val configured: List<HomeShortcut>,
)

private val widgetLock = Mutex()
private var widgetSelection: WidgetSelection? = null

private fun Context.widgetOwner(): WidgetOwner? {
    val profile = ProfileWorkOwner.capture(this) ?: return null
    if (!ProfileWorkOwner.isBound(this, profile)) return null
    val prefs = preferences
    return WidgetOwner(
        profile, currentHomeAccountIdentity(), resources.configuration.locales.toLanguageTags(),
        prefs.getBoolean(pauseListenHistoryKey, false), prefs.getBoolean(parentalControlEnabledKey, false),
        NetworkQualityHelper.isNetworkAvailable(this), prefs.getString(HOME_SHORTCUTS_KEY, null).orEmpty(),
        contentRevision.get(),
    )
}

internal fun widgetSelectionFresh(timestamp: Long, now: Long): Boolean =
    now - timestamp in 0L until 60_000L

internal data class WidgetShortcutSnapshot(val items: List<HomeShortcut>, val timestamp: Long)

internal suspend fun widgetShortcuts(
    context: Context,
    recommendationsOnly: Boolean,
    refresh: Boolean = false,
): List<HomeShortcut> =
    widgetShortcutSnapshot(context, recommendationsOnly, refresh).items

internal suspend fun widgetShortcutSnapshot(
    context: Context,
    recommendationsOnly: Boolean,
    refresh: Boolean = false,
): WidgetShortcutSnapshot =
    withContext(NzikDispatchers.DATA) {
        context.awaitLibraryReady()
        val localized = ContextCompat.getContextForLanguage(context)
        widgetLock.withLock {
            val now = SystemClock.elapsedRealtime()
            val owner = localized.widgetOwner() ?: return@withLock WidgetShortcutSnapshot(emptyList(), now)
            val selection = widgetSelection?.takeIf {
                !refresh && it.owner == owner && widgetSelectionFresh(it.timestamp, now)
            } ?: localized.loadSelection(owner, now)
            if (owner != localized.widgetOwner()) return@withLock WidgetShortcutSnapshot(emptyList(), now)
            widgetSelection = selection
            WidgetShortcutSnapshot(if (recommendationsOnly) selection.automatic else selection.configured, selection.timestamp)
        }
    }

private suspend fun Context.loadSelection(owner: WidgetOwner, now: Long): WidgetSelection {
    val config = decodeShortcuts(owner.config)
    val activity = homeActivityFlow(this, true, owner.paused, owner.parental, config).first()
    val destinations = builtInShortcuts()
    val snapshot = snapshotFor(owner.profile.id, owner.account)
    val suggestions = snapshot?.items.orEmpty()
    val configured = activity.selection(
        config, destinations, suggestions, owner.online, owner.parental, snapshot?.manualRevision ?: 0,
        snapshot?.replaced.orEmpty(), snapshot?.previous.orEmpty(), owner.account.shortcutOwner(),
    )
    val exclusions = config.hidden.toHashSet() + snapshot?.replaced.orEmpty()
    val candidates = buildList {
        addAll(destinations.filter { it.type == "favorites" })
        addAll(homeShortcuts(activity, suggestions, owner.online, owner.parental))
        addAll(destinations.filter { it.type == "top" })
    }
    val automatic = widgetRecommendations(candidates, exclusions, owner.parental) { limit ->
        Database.songTable.all(limit = limit).first().map { it.asShortcut() }
    }
    val covers = (configured + automatic).distinctBy { it.key }.filter {
        it.type in setOf("playlist", "rewindPlaylist") && it.artwork.isNullOrBlank()
    }.associate { item ->
        item.key to Database.songPlaylistMapTable.sortSongsByPosition(item.id.toLong(), 1)
            .first().firstOrNull()?.thumbnailUrl
    }
    fun withCover(item: HomeShortcut) = item.copy(artwork = item.artwork ?: covers[item.key])
    return WidgetSelection(owner, now, automatic.map(::withCover), configured.map(::withCover))
}

internal suspend fun widgetRecommendations(
    candidates: List<HomeShortcut>,
    exclusions: Set<String>,
    parental: Boolean,
    library: suspend (Int) -> List<HomeShortcut>,
): List<HomeShortcut> {
    val selected = linkedMapOf<String, HomeShortcut>()
    fun include(items: List<HomeShortcut>) {
        for (item in items) {
            if (item.key !in exclusions && item.valid() && allowedTitle(item.title, parental)) {
                selected.putIfAbsent(item.key, item)
                if (selected.size == QUICK_ACCESS_SIZE) break
            }
        }
    }

    include(candidates)
    var limit = 32
    while (selected.size < QUICK_ACCESS_SIZE) {
        val songs = library(limit)
        include(songs)
        if (songs.size < limit || limit == Int.MAX_VALUE) break
        limit = (limit * 2L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
    return selected.values.toList()
}
