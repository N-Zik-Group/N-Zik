package app.n_zik.android.design.dialog.common.browseid

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.design.dialog.common.input.InputDialog
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.glass.controls.GlassTextField
import app.n_zik.android.design.glass.dialog.GlassDialogIconButton as IconButton
import app.n_zik.android.design.glass.dialog.glassDialogButtonBackground
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.innertube.Innertube

@Composable
internal fun <T : Innertube.Item> BrowseIdSearchContent(
    search: BrowseIdSearch<T>,
    contentType: String,
    saving: Boolean,
    subtitle: (T) -> String,
    artworkShape: @Composable () -> Shape = { thumbnailShape() },
    onSelect: (T, String) -> Unit,
) {
    val results = search.results

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassTextField(
                value = search.query,
                onValueChange = { search.query = it },
                placeholder = { Text(stringResource(R.string.search_title)) },
                modifier = Modifier.weight(1f),
                colors = InputDialog.defaultTextFieldColors(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { search.submit() }
                ),
                singleLine = true
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                foregroundFilm = surfaceColor(colorPalette().background2),
                onClick = search::submit,
                modifier = Modifier.glassDialogButtonBackground(
                    backgroundColor = Color.Transparent,
                    shape = uiRoundnessShape(),
                    filmColor = surfaceColor(colorPalette().background2)
                )
            ) {
                Icon(
                    painter = painterResource(R.drawable.search),
                    contentDescription = stringResource(R.string.search_title),
                    tint = colorPalette().text,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        val rowFade = rememberShimmerRows(search.isSearching, 0)
        search.Feedback()
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
            if (search.isSearching) {
                items(5, key = { "browse-id-loading-$it" }, contentType = { "loading" }) {
                    LazyShimmer(rowFade) {
                        BrowseIdSearchResultRow(artworkShape = artworkShape(), loading = true)
                    }
                }
            } else if (results?.isEmpty() == true) {
                item(key = "empty") { Spacer(Modifier.height(160.dp)) }
            } else if (results != null) {
                items(results, key = { it.key }, contentType = { contentType }) { item ->
                    BrowseIdSearchResultRow(
                        artworkShape = artworkShape(),
                        thumbnailUrl = item.thumbnail?.url,
                        title = item.title.orEmpty(),
                        subtitle = subtitle(item),
                        modifier = rowFade.modifier(0).animateItem(fadeInSpec = null).clickable(
                            interactionSource = null,
                            indication = shapedPressIndication(uiRoundnessShape()),
                            enabled = !saving,
                        ) {
                            val browseId = item.key.takeIf(String::isNotBlank) ?: return@clickable
                            val newId = "$MODIFIED_PREFIX$browseId"
                            onSelect(item, newId)
                        },
                    )
                }
            }
        }
    }
}
