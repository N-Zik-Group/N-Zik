package app.n_zik.android.feature.settings.components.ai

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.shared.SettingsInputDialog

internal fun isValidCustomItemLimit(input: String): Boolean =
    input.length in 1..9 && input.all(Char::isDigit)

@Composable
internal fun CustomItemLimitDialog(currentLimit: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val title = stringResource(R.string.statistics_max_number_of_items)
    SettingsInputDialog(
        title = title,
        initialValue = currentLimit.toString(),
        placeholder = title,
        keyboardType = KeyboardType.Number,
        isValid = ::isValidCustomItemLimit,
        onDismiss = onDismiss,
        onSetValue = { onSave(it.toInt().coerceAtLeast(1)) },
    ).apply {
        showDialog()
        Render()
    }
}
