package app.n_zik.android.feature.library.songs.dialog.metadata

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.TextFieldValue
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.glass.controls.GlassTextField as TextField
import app.n_zik.android.design.loading.rememberShimmerTransition
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.layout.modifiers.shimmerEffect

@Composable
internal fun MetadataTextField(
    label: String,
    fieldValue: TextFieldValue,
    loading: Boolean,
    enabled: Boolean,
    keyboardOption: KeyboardOptions,
    onValueChange: (TextFieldValue) -> Unit,
) {
    val transition = rememberShimmerTransition(loading)
    val fieldModifier = Modifier.fillMaxWidth().then(transition.contentModifier())
    Box {
        TextField(
            value = fieldValue,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = keyboardOption,
            enabled = enabled,
            modifier = if (loading) fieldModifier.clearAndSetSemantics {} else fieldModifier,
            colors = InputDialog.defaultTextFieldColors()
        )
        transition.Placeholder(Modifier.matchParentSize()) {
            Spacer(Modifier.fillMaxSize().clip(uiRoundnessShape()).shimmerEffect())
        }
    }
}
