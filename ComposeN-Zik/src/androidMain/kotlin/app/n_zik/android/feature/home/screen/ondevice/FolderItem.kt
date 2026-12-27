package app.n_zik.android.feature.home.screen.ondevice

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import app.n_zik.android.R
import app.n_zik.android.design.items.LibrarySongLayout
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.options.LibraryDisplay

@Composable
fun FolderItem(
    text: String?,
    modifier: Modifier = Modifier,
    backgroundColor: Color = colorPalette().background0,
    shimmer: Boolean = false,
    display: LibraryDisplay = LibraryDisplay.STANDARD,
    onClick: () -> Unit = {}
) {
    LibrarySongLayout(
        display = display,
        modifier = modifier.fillMaxWidth()
            .clip(uiRoundnessShape())
            .background(backgroundColor)
            .clickable(enabled = !shimmer, onClick = onClick),
        artwork = {
            Icon(
                painter = painterResource(R.drawable.folder),
                tint = colorPalette().text,
                contentDescription = stringResource(R.string.library_on_device_title),
                modifier = Modifier.fillMaxSize(),
            )
        },
        details = { width ->
            Box(width) {
                if (shimmer) ItemTextPlaceholder(text, typography().m, width = 0.45f)
                else BasicText(
                    text = text.orEmpty(),
                    style = typography().m.copy(colorPalette().text),
                    maxLines = if (display.isGrid || display == LibraryDisplay.DETAILED) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}
