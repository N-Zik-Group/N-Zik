package app.n_zik.android.feature.library.artists.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuMetadataText
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography

@Composable
internal fun ArtistActionList(buttons: List<Button?>, navigation: Button?) {
    ListMenu.Menu(title = null, showDragHandle = false) {
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        for (index in 0..1) (buttons.getOrNull(index) as? MenuIcon)?.ListMenuItem()
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        for (index in 2..4) (buttons.getOrNull(index) as? MenuIcon)?.ListMenuItem()
        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        (navigation as? MenuIcon)?.ListMenuItem()
    }
}

@Composable
internal fun ArtistActionGrid(buttons: List<Button?>, navigation: Button?) {
    GridMenu.Menu(title = null, showDragHandle = false) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        }
        for (index in 0..1) buttons.getOrNull(index)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        for (index in 2..4) buttons.getOrNull(index)?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        }
        navigation?.let { button -> item { (button as? MenuIcon)?.GridMenuItem() } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ArtistMenuLabels(
    title: String,
    subscribersCount: String?,
    disableScrollingText: Boolean,
    modifier: Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
    ) {
        MenuMetadataText(
            text = title,
            style = typography().xs.semiBold.copy(
                color = colorPalette().text,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
        )

        subscribersCount?.let {
            if (it.isNotBlank()) {
                MenuMetadataText(
                    text = it,
                    style = typography().xxs.semiBold.secondary.copy(
                        color = colorPalette().textSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                )
            }
        }
    }
}
