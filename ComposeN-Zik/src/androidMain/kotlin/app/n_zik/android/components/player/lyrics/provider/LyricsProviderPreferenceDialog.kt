package app.n_zik.android.components.player.lyrics.provider

import androidx.compose.runtime.Composable
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.enums.lyrics.LyricsType
import androidx.compose.runtime.MutableState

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
