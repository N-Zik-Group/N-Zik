package app.n_zik.android.feature.home.screen

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

import app.n_zik.android.data.ondevice.DeviceLibraryResults
import app.n_zik.android.data.ondevice.DeviceLibrarySnapshot
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession

/** A null result keeps the grid loading until the active profile has a device snapshot. */
@Composable
internal fun rememberHomeDeviceGroups(
    context: Context,
    owner: LifecycleOwner,
    profile: String,
    enabled: Boolean,
    preview: ThemePreviewSession?,
    ids: (DeviceLibrarySnapshot) -> Set<String>,
): Set<String>? {
    var groups by remember(profile, preview, ids) {
        mutableStateOf(if (preview == null) DeviceLibraryResults.current(profile)?.let(ids) else emptySet())
    }
    LaunchedEffect(context, owner, profile, enabled, preview, ids) {
        if (preview != null || !enabled) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            context.observeDeviceLibrary().collect { groups = ids(it) }
        }
    }
    return groups
}

/** Device collections use the current scan. Online and local rows follow the selected source. */
internal class HomeGroupFilter(
    private val source: FilterBy,
    private val eligibleDeviceIds: Set<String>,
    private val deviceOnly: Boolean,
    private val showDisliked: Boolean,
) {
    fun accepts(id: String, device: Boolean, disliked: Boolean, youtube: Boolean): Boolean = when {
        disliked && !deviceOnly && !showDisliked -> false
        device -> id in eligibleDeviceIds
        deviceOnly -> false
        else -> when (source) {
            FilterBy.All -> true
            FilterBy.YoutubeLibrary -> youtube
            FilterBy.Local -> !youtube
        }
    }
}
