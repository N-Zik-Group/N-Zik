package app.n_zik.android.ui.screens.player.queue

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.queue.QueueFilterSurface
import app.n_zik.android.components.ui.buttons.ButtonsRow
import app.n_zik.android.playback.utils.NZikRadio

@Composable
internal fun RadioFilters(radio: NZikRadio) {
    val filters = radio.radioFilters
    if (filters.isEmpty()) return
    QueueFilterSurface {
        ButtonsRow(
            chips = filters.map { it.id to it.title },
            currentValue = filters.firstOrNull { it.selected }?.id.orEmpty(),
            onValueUpdate = radio::selectRadioFilter,
            contentPadding = PaddingValues(horizontal = 12.dp),
        )
    }
}
