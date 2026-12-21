package app.n_zik.android.components.settings.appearance.preview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.components.navigation.scaffold.Skeleton
import app.n_zik.android.components.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.creators.ThemeStoreCreatorTarget
import app.n_zik.android.components.settings.appearance.preview.creators.creatorProfileSettingsRoute
import app.n_zik.android.components.settings.appearance.preview.store.StoreLoadingLine
import app.n_zik.android.components.settings.appearance.preview.store.StoreSeeButton
import app.n_zik.android.components.settings.appearance.preview.store.StoreTab
import app.n_zik.android.components.settings.appearance.preview.store.ThemeStoreLanding
import app.n_zik.android.components.settings.appearance.preview.store.canonicalStoreTags
import app.n_zik.android.components.settings.common.controls.SettingsDescription
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.enums.navigation.NavigationBarPosition
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography

internal enum class ThemeStoreSection(val routeKey: String, val label: Int, val downloaded: Boolean = false) {
    New("new", R.string.theme_store_new),
    Official("official", R.string.theme_store_official_section),
    Glass("glass", R.string.theme_store_glass_section),
    Community("community", R.string.theme_store_community_section),
    Authors("authors", R.string.theme_store_authors),
    Stock("downloaded-stock", R.string.theme_store_downloaded_stock, downloaded = true),
    Imported("downloaded-imported", R.string.theme_store_downloaded_imported, downloaded = true),
    DownloadedOfficial("downloaded-official", R.string.theme_store_downloaded_official, downloaded = true),
    DownloadedStore("downloaded-store", R.string.theme_store_downloaded_store, downloaded = true);

    fun includes(theme: StoreTheme, verifiedIds: Set<Long>?): Boolean = when (this) {
        New, Authors -> true
        Stock, Imported, DownloadedOfficial, DownloadedStore -> false
        Official -> verifiedIds?.contains(theme.author.githubId) == true
        Glass -> "glass" in theme.tags.canonicalStoreTags()
        Community -> verifiedIds?.contains(theme.author.githubId) == false
    }
}

internal const val THEME_STORE_CREATOR_TAB = "creator"

internal val ThemeStoreGutter = 12.dp

@Composable
internal fun ThemeStoreScreen(
    navController: NavController,
    miniPlayer: @Composable () -> Unit,
    section: ThemeStoreSection? = null,
    creatorId: Long? = null,
    startInCreatorTab: Boolean = false,
    creatorTargetKey: String? = null,
) {
    val title = stringResource(if (creatorId != null) R.string.theme_store_creator else section?.label ?: R.string.theme_store_title)
    val floating = NavigationBarPosition.BottomFloating.isCurrent()
    val bottom = Dimensions.navBarBottomPadding(floating) + if (floating) 10.dp else 15.dp
    Skeleton(
        navController = navController,
        topInsetHandledByContent = true,
        miniPlayer = miniPlayer,
        navBarContent = { item -> item(0, title, R.drawable.ui) },
    ) { _ ->
        ThemeStoreLanding(
            title = title,
            padding = rememberPageChromeContentPadding(PaddingValues(start = ThemeStoreGutter, end = ThemeStoreGutter, bottom = bottom)),
            section = section,
            creatorId = creatorId,
            initialTab = if (startInCreatorTab) StoreTab.Creator else StoreTab.Explore,
            creatorTarget = ThemeStoreCreatorTarget.entries.firstOrNull { it.routeKey == creatorTargetKey },
            onOpenCreator = { id -> navController.navigate("${NavRoutes.themeStoreCreator.name}/$id") },
            onEditCreator = { navController.navigate(NavRoutes.themeStoreCreatorSettings.name) { launchSingleTop = true } },
            onOpenCreatorProfileTarget = { target ->
                navController.navigate(creatorProfileSettingsRoute(target)) { launchSingleTop = true }
            },
            onSubmitTheme = { id -> navController.navigate("${NavRoutes.themeStoreSubmission.name}/$id") },
            onSeeAll = { target -> navController.navigate("${NavRoutes.themeStoreNew.name}?section=${target.routeKey}") },
            onOpenTheme = { theme -> navController.navigate("${NavRoutes.themeStoreDetail.name}/${theme.themeId}/${theme.revision}") },
        )
    }
}

@Composable
internal fun StoreSectionHeader(label: Int, themeCount: Int? = null, onSeeAll: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val title = if (themeCount == null) stringResource(label) else stringResource(label, themeCount)
        val style = typography().xs.copy(color = colorPalette().text, fontWeight = FontWeight.SemiBold)
        if (themeCount != null && forceLoadingShimmerPreview()) StoreLoadingLine(title, style)
        else BasicText(title, style = style, modifier = Modifier.semantics { heading() })
        if (onSeeAll != null) {
            StoreSeeButton(R.string.theme_store_see_all, onSeeAll)
        }
    }
}

@Composable
internal fun StoreEmptyMessage(textRes: Int, modifier: Modifier) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        SettingsDescription(stringResource(textRes), Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}
