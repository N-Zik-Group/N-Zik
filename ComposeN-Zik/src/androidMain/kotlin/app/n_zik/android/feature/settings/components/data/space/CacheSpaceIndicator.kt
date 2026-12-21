package app.n_zik.android.feature.settings.components.data.space

import android.content.SharedPreferences
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.profilePreferences
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.storage.settingsProfileFor
import app.n_zik.android.data.settings.coilDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerCustomCacheKey
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.options.CacheType
import app.n_zik.android.data.settings.options.CoilDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.loading.ProgressIndicator
import app.n_zik.android.design.loading.ProgressIndicatorCircular
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography

@Composable
private fun <T> SharedPreferences.observeCachePreference(key: String? = null, read: () -> T): T {
    val state = remember(this, key) { mutableStateOf(read()) }
    DisposableEffect(this, key) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == null || key == null || changed == key) state.value = read()
        }
        registerOnSharedPreferenceChangeListener(listener)
        state.value = read()
        onDispose { unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return state.value
}

@Composable
private fun rememberCacheOwnerPreferences(item: ProfileDataItem): SharedPreferences {
    val context = LocalContext.current.applicationContext
    val owner = context.profilePreferences.observeCachePreference {
        settingsProfileFor(context, getActiveProfile(context), item)
    }
    return profileDataPrefs(context, owner)
}

internal data class StreamingCacheLimit(
    val mode: ExoPlayerDiskCacheMaxSize,
    val bytes: Long?,
)

@Composable
internal fun rememberStreamingCacheLimit(): StreamingCacheLimit {
    val preferences = rememberCacheOwnerPreferences(ProfileDataItem.MEDIA_CACHE)
    return preferences.observeCachePreference {
        val mode = preferences.getEnum(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.`2GB`)
        StreamingCacheLimit(mode, mode.configuredMaxBytes(preferences.getInt(exoPlayerCustomCacheKey, 32)))
    }
}

@Composable
internal fun rememberDownloadCacheLimit(): ExoPlayerDiskDownloadCacheMaxSize {
    val preferences = rememberCacheOwnerPreferences(ProfileDataItem.DOWNLOADS)
    return preferences.observeCachePreference(exoPlayerDiskDownloadCacheMaxSizeKey) {
        preferences.getEnum(exoPlayerDiskDownloadCacheMaxSizeKey, ExoPlayerDiskDownloadCacheMaxSize.`2GB`)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
internal fun CacheSpaceIndicator(

    cacheType: CacheType = CacheType.Images,
    circularIndicator: Boolean = false,
    horizontalPadding: Dp = 12.dp,
    showCacheInfo: Boolean = true,
    downloadCacheLimit: ExoPlayerDiskDownloadCacheMaxSize = rememberDownloadCacheLimit(),
    streamingCacheLimit: StreamingCacheLimit = rememberStreamingCacheLimit(),
) {

    val coilDiskCacheMaxSize by rememberPreference(
        coilDiskCacheMaxSizeKey,
        CoilDiskCacheMaxSize.`128MB`
    )
    val maxCacheSize = when (cacheType) {
        CacheType.Images -> coilDiskCacheMaxSize.bytes
        CacheType.CachedSongs -> streamingCacheLimit.bytes
        CacheType.DownloadedSongs -> downloadCacheLimit.persistentMaxBytes
    } ?: return

    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current

    val currentCacheSize = when (cacheType) {
        CacheType.Images -> remember { ImageCacheFactory.getCacheSize() }
        CacheType.CachedSongs -> {
            val bytes by remember(binder) {
                binder?.streamingCacheTotals?.map { it?.bytes ?: 0L }?.distinctUntilChanged() ?: flowOf(0L)
            }.collectAsStateWithLifecycle(initialValue = 0L, context = NzikDispatchers.DATA)
            bytes
        }
        CacheType.DownloadedSongs -> {
            val bytes by remember(binder) {
                binder?.downloadCacheBytes ?: flowOf(0L)
            }.collectAsStateWithLifecycle(initialValue = 0L, context = NzikDispatchers.DATA)
            bytes
        }
    }

    val maxCacheSizeText = when (cacheType) {
        CacheType.Images -> coilDiskCacheMaxSize.text
        CacheType.CachedSongs -> if (streamingCacheLimit.mode == ExoPlayerDiskCacheMaxSize.Custom) {
            Formatter.formatShortFileSize(context, maxCacheSize)
        } else streamingCacheLimit.mode.text
        CacheType.DownloadedSongs -> downloadCacheLimit.text
    }

    val targetProgress = if (maxCacheSize > 0) (currentCacheSize.toFloat() / maxCacheSize).coerceIn(0f, 1f) else 0f
    val progressValue by animateFloatAsState(targetValue = targetProgress)

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalPadding, vertical = 12.dp)) {
        if (!circularIndicator) {
            ProgressIndicator(
                progress = progressValue,
                strokeCap = StrokeCap.Round,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            ProgressIndicatorCircular(
                progress = progressValue,
                strokeCap = StrokeCap.Round,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showCacheInfo) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                BasicText(
                    text = "${Formatter.formatShortFileSize(context, currentCacheSize)} / $maxCacheSizeText",
                    style = typography().xxs.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = colorPalette().textSecondary)
                )
            }
        }
    }
}
