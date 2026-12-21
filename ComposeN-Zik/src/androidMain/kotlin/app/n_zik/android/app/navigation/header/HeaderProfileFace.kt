package app.n_zik.android.app.navigation.header

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.FaceAvatar
import app.n_zik.android.data.profiles.preferences.ProfileFace
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.preferences.loadActiveProfileFace
import app.n_zik.android.data.profiles.preferences.profileFaceUpdateTrigger
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview

/** The root retains a resolved avatar while side headers are replaced during navigation. */
internal val LocalHeaderProfileFace = compositionLocalOf<ProfileFace?> { null }

internal fun initialHeaderProfileFace(defaultName: String): ProfileFace =
    ProfileFace(defaultName, FaceAvatar.Initials(defaultName))

@Composable
internal fun rememberHeaderProfileFace(): ProfileFace {
    val defaultName = stringResource(R.string.profile_base_name)
    if (LocalThemePreview.current != null) return initialHeaderProfileFace(defaultName)
    val context = LocalContext.current
    val activeProfile = getActiveProfile(context)
    val faceTrigger = encryptedPreferencesUpdateTrigger + profileFaceUpdateTrigger
    var face by remember(activeProfile, defaultName) { mutableStateOf(initialHeaderProfileFace(defaultName)) }
    LaunchedEffect(activeProfile, faceTrigger, defaultName) {
        val resolved = withContext(NzikDispatchers.DATA) {
            runCatching { loadActiveProfileFace(context, defaultName) }
                .onFailure { Timber.tag("ActionBar").e(it, "Failed to resolve the active profile face") }
                .getOrNull()
        }
        if (resolved != null) face = resolved
    }
    return face
}
