package app.n_zik.android.feature.player.components.artwork

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import timber.log.Timber

import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.artwork.rememberDisplayArtworkSource
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.theme.DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.core.coroutines.NzikDispatchers

internal const val ARTWORK_METADATA_GRACE_MS = 350L

/** Source changes load once; brightness and mode changes only derive display roles. */
@Composable
fun rememberArtworkDisplayColors(
    uri: String?,
    isDark: Boolean,
    revision: String? = null,
    awaitArtworkMetadata: Boolean = false,
): ArtworkDisplayColors? = rememberArtworkDisplayResult(uri, isDark, revision, awaitArtworkMetadata).colors

internal data class ArtworkDisplayResult(val colors: ArtworkDisplayColors?, val resolved: Boolean)

@Composable
internal fun rememberScopedArtworkColorRevision(uri: String?, profile: String): Long {
    val observation = remember(uri, profile) { SharedArtworkColors.observe(uri, profile) } ?: return 0L
    return key(observation) {
        observation.revision.collectAsStateWithLifecycle(context = NzikDispatchers.DATA).value
    }
}

@Composable
internal fun rememberArtworkDisplayResult(
    uri: String?,
    isDark: Boolean,
    revision: String? = null,
    awaitArtworkMetadata: Boolean = false,
): ArtworkDisplayResult {
    val visibility = MediaVisibility.current
    if (visibility.hidden) return ArtworkDisplayResult(colors = null, resolved = true)
    val context = LocalContext.current.applicationContext
    val profile = ImageCacheFactory.rememberArtworkProfile()
    val preferences = remember(context, profile) { context.preferences }
    var keepDark by remember(preferences) { mutableStateOf(preferences.getBoolean(
        dynamicThemeRespectBrightnessKey, DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT)) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == dynamicThemeRespectBrightnessKey || key == null) keepDark = preferences.getBoolean(
                dynamicThemeRespectBrightnessKey, DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        // Close the initial read/register window without waiting for another preference write.
        keepDark = preferences.getBoolean(dynamicThemeRespectBrightnessKey, DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val generation by SharedArtworkColors.generation.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val sourceRevision = rememberScopedArtworkColorRevision(uri, profile)
    val displayedSource = rememberDisplayArtworkSource(uri, profile)
    val localRevision = ImageCacheFactory.rememberLocalArtworkRevision(displayedSource, profile)
    var raw by remember(profile, visibility) { mutableStateOf<ArtworkColorSnapshot?>(null) }
    val missingUri = uri.isNullOrBlank() || uri == "null"
    val request = remember(uri, profile, revision, generation, sourceRevision, localRevision, awaitArtworkMetadata, visibility) {
        Any()
    }
    var completedRequest by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(request) {
        if (missingUri && awaitArtworkMetadata) delay(ARTWORK_METADATA_GRACE_MS)
        try {
            val loaded = SharedArtworkColors.load(context, uri, revision, profile = profile)
            currentCoroutineContext().ensureActive()
            if (!visibility.permitsMedia() || getActiveProfile(context) != profile) return@LaunchedEffect
            raw = loaded
            completedRequest = request
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (!visibility.permitsMedia() || getActiveProfile(context) != profile) return@LaunchedEffect
            raw = null
            completedRequest = request
            Timber.tag("ArtworkColors").w(error, "Unable to analyze artwork")
        }
    }
    val colors = remember(missingUri, awaitArtworkMetadata, raw, isDark, keepDark) {
        raw?.takeUnless { missingUri && !awaitArtworkMetadata }?.display(isDark, keepDark)
    }
    return ArtworkDisplayResult(colors, completedRequest === request)
}
