package app.n_zik.android.feature.search.screen.online

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.HeaderNativeActionIconSize
import app.n_zik.android.feature.search.components.suggestions.SearchSuggestionEditAction
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.secondary

@Composable
internal fun OnlineSuggestionRow(
    query: String,
    modifier: Modifier,
    editQuery: () -> Unit,
    onSearch: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clip(uiRoundnessShape()).clickable(onClick = onSearch)
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(all = 16.dp)
    ) {
        Spacer(
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .size(20.dp)
        )

        BasicText(
            text = query,
            style = typography().s.secondary,
            modifier = Modifier
                .padding(horizontal = 8.dp)
                .weight(1f)
        )

        SearchSuggestionEditAction(onClick = editQuery) {
            Image(
                painter = painterResource(R.drawable.pencil),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette().textDisabled),
                modifier = Modifier
                    .size(HeaderNativeActionIconSize)
            )
        }
    }
}
