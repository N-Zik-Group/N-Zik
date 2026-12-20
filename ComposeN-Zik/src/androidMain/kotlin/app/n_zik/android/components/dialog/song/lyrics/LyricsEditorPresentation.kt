package app.n_zik.android.components.dialog.song.lyrics

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.DialogActionList
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.input.InputDialog
import app.n_zik.android.components.dialog.common.presence.dialogInputEnabled
import app.n_zik.android.components.glass.controls.GlassTextField as TextField
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography

@Composable
internal fun LyricsEditorActionDialog(
    onDismiss: () -> Unit,
    onModifyText: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    canExport: () -> Boolean,
) {
    DialogActionList(
        onDismiss = onDismiss,
        title = stringResource(R.string.lyrics_action_edit),
        actions = listOf(
            DialogButton(stringResource(R.string.lyrics_editor_modify_text), onModifyText),
            DialogButton(stringResource(R.string.lyrics_editor_import_file), onImport),
            DialogButton(
                stringResource(R.string.lyrics_editor_export_file),
                onExport,
                enabled = canExport()
            )
        )
    )
}

@Composable
internal fun LyricsEditorBody(
    getTitle: () -> String?,
    isImportPreview: () -> Boolean,
    isSaving: () -> Boolean,
    getValue: () -> TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    keyboardOption: KeyboardOptions,
    getErrorMessage: () -> String,
) {
    Column {
        getTitle()?.takeIf(String::isNotBlank)?.let { title ->
            Text(text = title, style = typography().s.copy(color = colorPalette().text))
        }
        if (isImportPreview()) {
            Text(
                text = stringResource(R.string.lyrics_editor_import_preview_note),
                style = typography().xs.copy(color = colorPalette().textSecondary),
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
        TextField(
            enabled = dialogInputEnabled && !isSaving(),
            value = getValue(),
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.lyrics_editor_title),
                    color = colorPalette().textDisabled
                )
            },
            maxLines = Int.MAX_VALUE,
            singleLine = false,
            keyboardOptions = keyboardOption,
            modifier = Modifier.fillMaxWidth().heightIn(
                max = (LocalConfiguration.current.screenHeightDp * 0.4f).dp
            ),
            colors = InputDialog.defaultTextFieldColors(),
            isError = getErrorMessage().isNotEmpty()
        )
        if (getErrorMessage().isNotEmpty()) {
            Text(text = getErrorMessage(), style = typography().xs.copy(color = colorPalette().text))
        }
    }
}
