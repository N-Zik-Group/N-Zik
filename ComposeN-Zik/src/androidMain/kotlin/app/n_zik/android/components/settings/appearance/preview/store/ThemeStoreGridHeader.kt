package app.n_zik.android.components.settings.appearance.preview.store

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.dialog.settings.shared.SettingsDialogTabRow
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview
import app.n_zik.android.components.ui.header.HeaderWithIcon

internal fun LazyGridScope.themeStoreGridHeader(
    title: String,
    lastSync: () -> Long?,
    showTabs: Boolean,
    activeTab: StoreTab,
    labels: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
) {
    item(key = "store-header", span = { GridItemSpan(maxLineSpan) }) {
        Column(Modifier.padding(bottom = 8.dp)) {
            HeaderWithIcon(
                title = title,
                iconId = R.drawable.color_palette,
                enabled = false,
                modifier = Modifier,
                showBetaBadge = showTabs,
                onClick = {},
            )
            lastSync()?.let {
                StoreLastSync(
                    it,
                    Modifier.padding(bottom = 8.dp),
                    shimmer = activeTab != StoreTab.Creator && forceLoadingShimmerPreview(),
                )
            }
            if (showTabs) SettingsDialogTabRow(
                labels = labels,
                selectedTabIndex = selectedTabIndex,
                equalWidthWhenFitting = true,
                fittingLabelPadding = 8.dp,
                followNestedTarget = false,
                containerTestTag = "themeStoreTabs",
                onTabSelected = onTabSelected,
            )
        }
    }
}
