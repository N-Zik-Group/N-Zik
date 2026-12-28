package app.n_zik.android.feature.settings.components.common.search

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources
import app.n_zik.android.app.navigation.tabs.controls.Search

/** Match the current locale without changing the query used by the search index. */
@Composable
@ReadOnlyComposable
internal fun Search.matchesSetting(@StringRes label: Int, @StringRes alternative: Int = 0): Boolean {
    val query = inputValue
    if (query.isBlank()) return true
    val resources = LocalResources.current
    return resources.getString(label).contains(query, ignoreCase = true) ||
        alternative != 0 && resources.getString(alternative).contains(query, ignoreCase = true)
}

@Composable
@ReadOnlyComposable
internal fun Search.matchesSetting(@StringRes labels: IntArray): Boolean {
    val query = inputValue
    if (query.isBlank()) return true
    val resources = LocalResources.current
    return labels.any { resources.getString(it).contains(query, ignoreCase = true) }
}
