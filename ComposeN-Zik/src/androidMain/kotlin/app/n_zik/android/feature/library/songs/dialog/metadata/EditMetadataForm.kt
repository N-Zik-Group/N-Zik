package app.n_zik.android.feature.library.songs.dialog.metadata

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.n_zik.android.R

@Composable
internal fun EditMetadataForm(
    fields: List<EditMetadataDialog.EditableField>,
    isLoading: Boolean,
    coverArtBytes: ByteArray?,
    keyboardOption: KeyboardOptions,
    displayLabel: (String) -> String,
    canEdit: () -> Boolean,
    onChangeCover: () -> Unit,
    onValueChange: (Int, TextFieldValue) -> Unit,
) {
    val scrollState = rememberScrollState()
    val loadingDescription = stringResource(R.string.metadata_loading)

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .heightIn(max = 500.dp)
            .verticalScroll(scrollState).padding(24.dp)
            .then(if (isLoading) Modifier.semantics { stateDescription = loadingDescription } else Modifier)
    ) {
        if (isLoading) {
            EditMetadataCoverArt(null, enabled = false, loading = true, onChangeCover = {})
            EditMetadataDialog.STANDARD_TAGS.forEach { tag ->
                MetadataTextField(
                    label = displayLabel(tag),
                    fieldValue = TextFieldValue(),
                    loading = true,
                    enabled = false,
                    keyboardOption = keyboardOption,
                    onValueChange = {},
                )
            }
        } else {
            fields.forEachIndexed { index, field ->
                key(field.key) {
                    if (field.isCoverArt) {
                        EditMetadataCoverArt(
                            coverBytes = coverArtBytes,
                            enabled = canEdit(),
                            loading = false,
                            onChangeCover = onChangeCover,
                        )
                    } else {
                        MetadataTextField(
                            label = displayLabel(field.key),
                            fieldValue = field.value,
                            loading = false,
                            enabled = canEdit(),
                            keyboardOption = keyboardOption,
                            onValueChange = { newValue -> onValueChange(index, newValue) },
                        )
                    }
                }
            }
        }
    }
}
