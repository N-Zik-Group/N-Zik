package app.n_zik.android.design.dialog.common.selection

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.core.configuration.contentTranslationChoices
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.design.dialog.common.presence.DialogPresence

@Composable
internal fun ContentTranslationDialog(
    visible: Boolean,
    selected: Languages,
    onSelected: (Languages) -> Unit,
    onDismiss: () -> Unit,
) {
    DialogPresence(visible = visible) {
        ValueSelectorDialog(
            title = stringResource(R.string.common_translation_title),
            selectedValue = selected,
            onValueSelected = {
                onSelected(it)
                onDismiss()
            },
            valueText = { it.text },
            values = contentTranslationChoices,
            onDismiss = onDismiss,
        )
    }
}
