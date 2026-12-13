package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import app.n_zik.innertube.requests.HomePage

internal fun genericShelfSlot(index: Int) = "generic_ytm_section_$index"

/** Gives every generic carousel its own lazy slot so offscreen rows stay uncomposed. */
internal fun LazyListScope.genericYtmSectionItems(
    homePage: HomePage,
    content: @Composable (HomePage) -> Unit
) {
    itemsIndexed(
        items = homePage.sections,
        key = { index, _ -> genericShelfSlot(index) },
        contentType = { _, _ -> "generic_ytm_section" }
    ) { _, section ->
        content(homePage.copy(sections = listOf(section)))
    }
}
