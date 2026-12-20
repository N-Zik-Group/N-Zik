package app.n_zik.android.components.ui.screens.home.online

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State

import app.n_zik.innertube.requests.HomePage
import app.n_zik.android.components.ui.screens.home.loading.ShelfPlaceholder
import app.n_zik.android.components.ui.screens.home.loading.ShelfSlots

internal fun genericShelfSlot(index: Int) = "generic_ytm_section_$index"

/** Gives every generic carousel its own lazy slot so offscreen rows stay uncomposed. */
internal fun LazyListScope.genericYtmSectionItems(
    homePage: HomePage?,
    pending: Boolean = false,
    pendingOpacity: State<Float>? = null,
    retainPending: Boolean = false,
    forcePlaceholder: Boolean = false,
    placeholder: @Composable () -> Unit = {},
    content: @Composable (HomePage) -> Unit,
) {
    val received = homePage?.sections?.size ?: 0
    items(
        count = received + pendingGenericShelfCount(received, pending || retainPending),
        key = { genericShelfSlot(it) },
        contentType = { "generic_ytm_section" },
    ) { index ->
        val section = homePage?.sections?.getOrNull(index)
        ShelfSlots(pending || forcePlaceholder, empty = section == null, sharedAlpha = pendingOpacity) {
            if (homePage == null || section == null) ShelfPlaceholder(placeholder)
            else content(homePage.copy(sections = listOf(section)))
        }
    }
}
