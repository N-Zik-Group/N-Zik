package app.n_zik.android.ui.screens.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.components.ui.screens.home.quickpicks.QuickPicksAccountIdentity
import app.n_zik.android.components.ui.screens.home.quickpicks.currentQuickPicksAccountIdentity
import app.n_zik.android.compose.persist.persist
import app.n_zik.android.enums.HistoryType
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.encryptedPreferencesUpdateTrigger
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.syncImportHistoryKey
import app.n_zik.android.utils.useLoginForBrowseKey
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.HistoryPage

internal data class YouTubeHistoryState(
    val isAvailable: Boolean,
    val page: HistoryPage?,
    val isLoading: Boolean,
    val didRefreshFail: Boolean,
    val retry: () -> Unit,
)

@Composable
internal fun rememberYouTubeHistory(selectedHistoryType: HistoryType): YouTubeHistoryState {
    val context = LocalContext.current
    val syncImportHistory by rememberPreference(syncImportHistoryKey, false)
    val useLoginForBrowse by rememberPreference(useLoginForBrowseKey, true)
    val sessionGeneration = encryptedPreferencesUpdateTrigger
    val profileId = getActiveProfile(context)
    val onlineHistoryOwner = remember(profileId, sessionGeneration, useLoginForBrowse, syncImportHistory) {
        if (syncImportHistory && isYouTubeSyncEnabled()) {
            YouTubeHistoryOwner(profileId, currentQuickPicksAccountIdentity())
        } else null
    }
    val historyType = if (onlineHistoryOwner == null) HistoryType.History else selectedHistoryType

    var isLoading by remember(onlineHistoryOwner) { mutableStateOf(false) }
    var didRefreshFail by remember(onlineHistoryOwner) { mutableStateOf(false) }
    var retryCount by remember { mutableIntStateOf(0) }

    var cachedHistory by persist<CachedYouTubeHistory>("home/history/accountPage")
    val historyPage = cachedHistory?.takeIf { it.owner == onlineHistoryOwner }?.page
    LaunchedEffect(historyType, onlineHistoryOwner, sessionGeneration, retryCount) {
        val owner = onlineHistoryOwner ?: return@LaunchedEffect
        if (historyType != HistoryType.YTMHistory) return@LaunchedEffect

        fun ownerStillCurrent(): Boolean =
            owner.profileId == getActiveProfile(context) && owner.account == currentQuickPicksAccountIdentity() &&
                isYouTubeSyncEnabled()

        isLoading = true
        try {
            val result = withContext(NzikDispatchers.DATA) {
                if (!ownerStillCurrent()) return@withContext null
                YtMusic.getHistory(setLogin = true)
            } ?: return@LaunchedEffect
            (result.exceptionOrNull() as? CancellationException)?.let { throw it }
            if (sessionGeneration != encryptedPreferencesUpdateTrigger || !ownerStillCurrent()) return@LaunchedEffect
            result.getOrNull()?.let { cachedHistory = CachedYouTubeHistory(owner, it) }
            didRefreshFail = result.isFailure
        } finally {
            isLoading = false
        }
    }

    return YouTubeHistoryState(
        isAvailable = onlineHistoryOwner != null,
        page = historyPage,
        isLoading = isLoading,
        didRefreshFail = didRefreshFail,
        retry = { retryCount++ },
    )
}

private data class YouTubeHistoryOwner(val profileId: String, val account: QuickPicksAccountIdentity)

private data class CachedYouTubeHistory(val owner: YouTubeHistoryOwner, val page: HistoryPage)
