package app.n_zik.android.components.ui.screens.home.quickpicks

import java.util.concurrent.atomic.AtomicLong

import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.utils.NetworkQualityHelper
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.pauseListenHistoryKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.widget.refreshHomeWidgets

internal fun Context.builtInShortcuts() = shortcutDestinations.map { (type, label) ->
    HomeShortcut(type, "", getString(label))
}

internal fun HomeActivityData.selection(
    config: ShortcutConfig,
    destinations: List<HomeShortcut>,
    suggestions: List<HomeShortcut>,
    online: Boolean,
    parental: Boolean,
): List<HomeShortcut> {
    val automatic = homeShortcuts(this, suggestions, online, parental)
    val top = destinations.filter { it.type == "top" }
    return config.resolve(automatic + top, destinations + automatic + library + pinnedSongs, parental)
}

private data class Suggestions(
    val profile: String,
    val account: HomeAccountIdentity,
    val items: List<HomeShortcut>,
)

@Volatile private var homeSuggestionsSnapshot: Suggestions? = null
private val contentRevision = AtomicLong()

internal fun publishHomeShortcuts(context: Context, profile: String, suggestions: List<HomeShortcut>) {
    if (profile != getActiveProfile(context)) return
    homeSuggestionsSnapshot = Suggestions(profile, currentHomeAccountIdentity(), suggestions)
    contentRevision.incrementAndGet()
    refreshHomeWidgets(context)
}

internal fun suggestionsFor(profile: String): List<HomeShortcut> =
    homeSuggestionsSnapshot?.takeIf {
        it.profile == profile && it.account == currentHomeAccountIdentity()
    }?.items.orEmpty()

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

internal suspend fun widgetShortcuts(context: Context, recommendationsOnly: Boolean): List<HomeShortcut> =
    withContext(NzikDispatchers.DATA) {
        context.awaitLibraryReady()
        val localized = ContextCompat.getContextForLanguage(context)
        widgetLock.withLock {
            val owner = localized.widgetOwner() ?: return@withLock emptyList()
            val now = SystemClock.elapsedRealtime()
            val selection = widgetSelection?.takeIf {
                it.owner == owner && now - it.timestamp in 0L until 60_000L
            } ?: localized.loadSelection(owner, now)
            if (owner != localized.widgetOwner()) return@withLock emptyList()
            widgetSelection = selection
            if (recommendationsOnly) selection.automatic else selection.configured
        }
    }

private suspend fun Context.loadSelection(owner: WidgetOwner, now: Long): WidgetSelection {
    val config = decodeShortcuts(owner.config)
    val activity = homeActivityFlow(this, true, owner.paused, owner.parental, config).first()
    val destinations = builtInShortcuts()
    val suggestions = suggestionsFor(owner.profile.id)
    val configured = activity.selection(config, destinations, suggestions, owner.online, owner.parental)
    val automatic = buildList {
        addAll(destinations.filter { it.type == "favorites" })
        addAll(homeShortcuts(activity, suggestions, owner.online, owner.parental))
        addAll(destinations.filter { it.type == "top" })
        if (size < QUICK_ACCESS_SIZE) {
            addAll(Database.songTable.all(limit = 32).first().map { it.asShortcut() })
        }
    }.filter { it.valid() && allowedTitle(it.title, owner.parental) }
        .distinctBy { it.key }.take(QUICK_ACCESS_SIZE)
    val covers = (configured + automatic).distinctBy { it.key }.filter {
        it.type in setOf("playlist", "rewindPlaylist") && it.artwork.isNullOrBlank()
    }.associate { item ->
        item.key to Database.songPlaylistMapTable.sortSongsByPosition(item.id.toLong(), 1)
            .first().firstOrNull()?.thumbnailUrl
    }
    fun withCover(item: HomeShortcut) = item.copy(artwork = item.artwork ?: covers[item.key])
    return WidgetSelection(owner, now, automatic.map(::withCover), configured.map(::withCover))
}
