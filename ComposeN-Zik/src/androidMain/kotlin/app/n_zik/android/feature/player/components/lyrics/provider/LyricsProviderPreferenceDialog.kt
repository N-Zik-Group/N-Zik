package app.n_zik.android.feature.player.components.lyrics.provider

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import app.n_zik.android.feature.lyrics.options.LyricsProvider
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.lyrics.options.LyricsType

@Composable
internal fun LyricsProviderPreferenceDialog(
    visible: Boolean,
    providerPreferences: Map<LyricsType, MutableState<String>>,
    onDismiss: () -> Unit,
) {
    DialogPresence(visible = visible) {
        LyricsProviderDialog(
            initialSelection = providerPreferences.mapValues { (mode, preference) ->
                LyricsProvider.decode(mode, preference.value)
            },
            onDismiss = onDismiss,
            onApply = { selection ->
                selection.forEach { (mode, providers) ->
                    val preference = providerPreferences.getValue(mode)
                    if (providers != LyricsProvider.decode(mode, preference.value)) {
                        preference.value = LyricsProvider.encode(providers)
                    }
                }
                onDismiss()
            },
        )
    }
}
