package app.n_zik.android.repository

import app.n_zik.android.playback.services.isLocal

import androidx.core.content.edit
import app.n_zik.android.components.ui.screens.home.quickpicks.QuickPicksAccountIdentity
import app.n_zik.android.components.ui.screens.home.quickpicks.currentQuickPicksAccountIdentity
import app.n_zik.android.core.database.Database
import app.n_zik.android.appContext
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.enums.LocalRecommandationsNumber
import app.n_zik.android.models.Song
import app.n_zik.android.components.settings.accounts.isYouTubeLoggedIn
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.playEventsTypeKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.quickPicsRelatedPageKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.relatedPage
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import timber.log.Timber
import kotlin.time.Duration.Companion.days

object QuickPicksRepository {
    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

    private class Snapshot(
        val account: QuickPicksAccountIdentity,
        val generation: Long,
        val profile: String,
        val local: List<Song>,
        val related: Innertube.RelatedPage?,
        val seed: String?,
        val timestamp: Long,
    ) {
        fun current() = generation == Innertube.browseSessionGeneration.value &&
            account == currentQuickPicksAccountIdentity() && profile == getActiveProfile(appContext())
    }

    @Volatile
    private var snapshot: Snapshot? = null
    private val loading = MutableStateFlow(false)
    private const val CACHE_EXPIRATION = 1000 * 60 * 30

    /** Reads one coherent snapshot and never restores legacy unscoped recommendations. */
    fun currentSongs(online: Boolean): List<Song> {
        val cached = snapshot?.takeIf { it.current() } ?: return emptyList()
        return if (online) cached.local + cached.related?.songs.orEmpty().map { it.asSong } else cached.local
    }

    fun refreshIfNeeded(force: Boolean = false) {
        scope.launch {
            if (!loading.compareAndSet(expect = false, update = true)) return@launch
            try {
                val prefs = appContext().preferences
                val account = currentQuickPicksAccountIdentity()
                val generation = Innertube.browseSessionGeneration.value
                val profile = getActiveProfile(appContext())
                val cached = snapshot?.takeIf { it.current() }
                if (prefs.contains(quickPicsRelatedPageKey)) prefs.edit { remove(quickPicsRelatedPageKey) }
                val sameAccount = cached != null
                if (!force && cached != null && System.currentTimeMillis() - cached.timestamp <= CACHE_EXPIRATION &&
                    cached.local.isNotEmpty()
                ) return@launch
                val playEventType = prefs.getEnum(playEventsTypeKey, PlayEventsType.MostPlayed)

                val localRecommandationsNumber = try {
                    prefs.getEnum("LocalRecommandationsNumber", LocalRecommandationsNumber.SixQ)
                } catch (e: Exception) {
                    LocalRecommandationsNumber.SixQ
                }
                val localCount = localRecommandationsNumber.value
                val from = 18250.days.inWholeMilliseconds

                val songs = when (playEventType) {
                    PlayEventsType.MostPlayed ->
                        Database.eventTable.findSongsMostPlayedBetween(from = from, limit = localCount).first()
                    PlayEventsType.LastPlayed ->
                        Database.eventTable.findSongsLastPlayed(limit = localCount).first()
                    PlayEventsType.CasualPlayed ->
                        Database.eventTable.findSongsMostPlayedBetween(from = 0, limit = 100).first()
                }.distinctBy { it.id }
                val trending = (if (playEventType == PlayEventsType.CasualPlayed) songs.shuffled() else songs)
                    .take(localCount)
                val seed = trending.firstOrNull { !it.isLocal }?.id
                if (prefs !== appContext().preferences || generation != Innertube.browseSessionGeneration.value ||
                    account != currentQuickPicksAccountIdentity()
                ) return@launch
                val related = when {
                    seed != null && (force || !sameAccount || seed != cached.seed) ->
                        Innertube.relatedPage(seed, setLogin = isYouTubeLoggedIn() && Innertube.useLoginForBrowse)
                            ?.getOrNull()
                    seed != null -> cached?.related
                    else -> null
                }
                if (prefs !== appContext().preferences || account != currentQuickPicksAccountIdentity()) return@launch
                val result = Snapshot(account, generation, profile, trending, related, seed.takeIf { related != null }, System.currentTimeMillis())
                if (result.current()) snapshot = result
                Timber.tag("QuickPicksRepository").d("Success loadData")
            } catch (e: Exception) {
                Timber.tag("QuickPicksRepository").e(e, "Failed to load QuickPicks data")
            } finally {
                loading.value = false
            }
        }
    }
}
