package app.n_zik.android.components.dialog.song

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.TextFieldValue

import app.n_zik.android.components.dialog.common.InputDialog
import app.n_zik.android.components.glass.GlassTextField as TextField
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.shimmerEffect

@Composable
internal fun MetadataTextField(
    label: String,
    fieldValue: TextFieldValue,
    loading: Boolean,
    enabled: Boolean,
    keyboardOption: KeyboardOptions,
    onValueChange: (TextFieldValue) -> Unit,
) {
    val fieldModifier = Modifier.fillMaxWidth()
    TextField(
        value = fieldValue,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = keyboardOption,
        enabled = enabled,
        modifier = if (loading) fieldModifier.clip(uiRoundnessShape()).shimmerEffect()
            .drawWithContent {}.clearAndSetSemantics {} else fieldModifier,
        colors = InputDialog.defaultTextFieldColors()
    )
}
