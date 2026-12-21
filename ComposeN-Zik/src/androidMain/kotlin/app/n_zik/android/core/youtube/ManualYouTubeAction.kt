package app.n_zik.android.core.youtube

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.withContext

import app.n_zik.android.components.settings.accounts.isYouTubeLoggedIn
import app.n_zik.android.components.settings.accounts.isYouTubeLoginEnabled
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.extensions.youtubelogin.readYouTubeSession
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.settings.encryptedPreferences
import app.n_zik.android.core.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.core.settings.ytAccountChannelHandleKey
import app.n_zik.android.core.settings.ytAccountNameKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YouTubeAction
import app.n_zik.innertube.manualYouTubeAction

@Composable
internal fun rememberYouTubeAction(): YouTubeAction? = rememberYouTubeActionState()?.account

internal class YouTubeActionState(val account: YouTubeAction?)

/** A null state means the session is still resolving. */
@Composable
internal fun rememberYouTubeActionState(): YouTubeActionState? {
    val context = LocalContext.current.applicationContext
    val offline by OfflineMode.rememberEnabled()
    if (offline) return YouTubeActionState(null)
    val generation by Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    return key(generation, encryptedPreferencesUpdateTrigger) {
        produceState<YouTubeActionState?>(null) {
            value = YouTubeActionState(withContext(NzikDispatchers.DATA) {
                if (!isYouTubeLoggedIn() || !isYouTubeLoginEnabled()) return@withContext null
                val owner = ProfileWorkOwner.capture(context) ?: return@withContext null
                val secure = context.encryptedPreferences
                val label = secure.getString(ytAccountChannelHandleKey, null)?.takeIf(String::isNotBlank)
                    ?: secure.getString(ytAccountNameKey, null) ?: return@withContext null
                val stored = secure.readYouTubeSession().copy(visitorData = null)
                Innertube.manualYouTubeAction(label) {
                    Innertube.browseSessionGeneration.value == generation && !OfflineMode.enabled(context) &&
                        isYouTubeLoggedIn() && isYouTubeLoginEnabled() && ProfileWorkOwner.isBound(context, owner) &&
                        secure.readYouTubeSession().copy(visitorData = null) == stored &&
                        Innertube.youtubeSessionSnapshot().copy(visitorData = null) == stored.copy(authUser = stored.authUser ?: "0")
                }
            })
        }.value
    }
}
