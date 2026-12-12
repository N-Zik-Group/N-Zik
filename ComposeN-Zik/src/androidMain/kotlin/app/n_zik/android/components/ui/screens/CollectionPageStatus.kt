package app.n_zik.android.components.ui.screens

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.navigation.rememberPageChromeContentPadding
import app.n_zik.android.components.ui.UiButton
import app.n_zik.android.typography
import app.n_zik.android.ui.styling.Dimensions

/** Keeps loading and error feedback in the same scrollable safe area as collection rows. */
@Composable
internal fun CollectionPageStatus(
    contentPadding: PaddingValues = rememberPageChromeContentPadding(
        PaddingValues(bottom = Dimensions.bottomSpacer)
    ),
    content: @Composable BoxScope.() -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "collection-status", contentType = "collection-status") {
            Box(
                modifier = Modifier.fillParentMaxSize(),
                contentAlignment = Alignment.Center,
                content = content,
            )
        }
    }
}

@Composable
internal fun CollectionRetryStatus(
    message: String? = null,
    onRetry: (() -> Unit)? = null,
    @StringRes actionLabel: Int = R.string.common_action_retry,
    secondaryAction: @Composable () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (message != null) {
            BasicText(
                text = message,
                style = typography().s.copy(color = colorPalette().text, textAlign = TextAlign.Center),
            )
        }
        secondaryAction()
        if (onRetry != null) {
            UiButton(onClick = onRetry) { Text(stringResource(actionLabel)) }
        }
    }
}
