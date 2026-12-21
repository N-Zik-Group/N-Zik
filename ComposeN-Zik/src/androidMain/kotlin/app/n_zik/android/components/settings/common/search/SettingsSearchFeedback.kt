package app.n_zik.android.components.settings.common.search

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

import app.n_zik.android.R
import app.n_zik.android.components.search.SearchEmptyFeedback
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.core.settings.DataStoreUtils

internal val LocalSettingsSearchMessage = staticCompositionLocalOf<(String) -> Unit> { { Toaster.i(it) } }

/** Wait for typing to settle; recomposition and intermediate keystrokes never enqueue more toasts. */
@Composable
fun SettingsSearchEmptyFeedback(query: String, empty: Boolean) {
    SearchEmptyFeedback(query, empty, showMessage = LocalSettingsSearchMessage.current)
}

/** Resolves the explanation shown when a settings search target has a prerequisite. */
internal fun settingsTargetPrerequisiteMessage(
    context: Context,
    target: String,
    prerequisite: SearchPrerequisite?,
    unavailable: Boolean,
    unavailableMessage: String,
): String {
    val requirement = prerequisite?.let { required ->
        val labelRes = required.labelRes ?: AllSettingsEntryTargets.firstOrNull { it.id == required.target }?.labelRes
        labelRes?.let {
            val label = context.getString(it)
            val choices = (required.choices.map(context::getString) + required.literalChoices).joinToString(" / ")
            if (choices.isEmpty()) label else "$label › $choices"
        }
    }
    val rewindParents = if (unavailable) unavailableRewindNotificationParents(target) {
        DataStoreUtils.getBoolean(context, it, true)
    } else emptyList()
    return when {
        rewindParents.isNotEmpty() -> context.getString(
            R.string.settings_target_rewind_notification_prerequisite,
            rewindParents.joinToString(" / ", transform = context::getString),
        )
        requirement != null -> context.getString(R.string.settings_target_prerequisite, requirement)
        else -> unavailableMessage
    }
}
