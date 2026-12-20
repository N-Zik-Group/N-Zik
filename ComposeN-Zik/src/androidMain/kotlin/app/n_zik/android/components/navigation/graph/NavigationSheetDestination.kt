package app.n_zik.android.components.navigation.graph

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.n_zik.android.components.glass.menu.CustomModalBottomSheet
import androidx.compose.foundation.layout.statusBarsPadding
import app.n_zik.android.ui.styling.uiRoundnessShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NavigationSheetDestination(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val showSheet by rememberSaveable { mutableStateOf(true) }
    CustomModalBottomSheet(
        showSheet = showSheet,
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        modifier = Modifier.statusBarsPadding(),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        shape = uiRoundnessShape(),
        content = { content() },
    )
}
