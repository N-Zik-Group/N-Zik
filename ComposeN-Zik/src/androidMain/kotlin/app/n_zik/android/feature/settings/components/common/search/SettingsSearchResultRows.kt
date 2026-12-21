package app.n_zik.android.feature.settings.components.common.search

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.settings.components.accounts.isLastFmSettingsAvailable
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncBuild
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardContent
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSurface
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.navigation.GlobalPageItemRow
import app.n_zik.android.feature.settings.components.common.registry.OrganizedSettingsCards
import app.n_zik.android.feature.settings.components.common.registry.OrganizedSettingsCategories
import app.n_zik.android.feature.settings.components.common.registry.SettingsCardRegistryEntry
import app.n_zik.android.feature.settings.components.common.registry.SettingsCategory
import app.n_zik.android.feature.settings.components.common.registry.SettingsPageItem
import app.n_zik.android.feature.settings.components.common.registry.YouTubeSyncMasterKeywords
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.registry.displayTitle
import app.n_zik.android.feature.settings.components.common.registry.requiresYouTubeSyncBuild
import app.n_zik.android.integration.pip.supportsPictureInPicture
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape

/** Card titles are navigation results; matching child options never expand the card. */
internal fun searchSettingsCardResults(
    context: Context,
    query: String,
    lastFmSupported: Boolean = isLastFmSettingsAvailable(),
): List<SettingsCardRegistryEntry> {
    val needle = normalizedSettingsText(query)
    if (needle.isEmpty()) return emptyList()
    return OrganizedSettingsCards.filter { it.matchesSearch(context, needle, lastFmSupported = lastFmSupported) }
}

internal fun SettingsCardRegistryEntry.duplicatesCategoryResult(context: Context, categories: List<SettingsCategory>): Boolean {
    val category = categories.firstOrNull { it.id == categoryId() } ?: return false
    return normalizedSettingsText(displayTitle(context)) == normalizedSettingsText(context.getString(category.labelRes))
}

internal fun SettingsCardRegistryEntry.matchesSearch(
    context: Context,
    normalizedQuery: String,
    youtubeSyncSupported: Boolean = isYouTubeSyncBuild(),
    lastFmSupported: Boolean = isLastFmSettingsAvailable(),
): Boolean {
    if (!youtubeSyncSupported && requiresYouTubeSyncBuild()) return false
    if (!lastFmSupported && titleRes == R.string.settings_lastfm_title) return false
    val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val orderedQueryTerms = normalizedQuery.split(' ').sortedByDescending(String::length)
    fun matches(label: String): Boolean {
        val text = normalizedSettingsText(label)
        return text.contains(normalizedQuery) || matchesSettingsTerms(text.split(' ').toSet(), orderedQueryTerms)
    }
    val keywords = when {
        !youtubeSyncSupported && titleRes == R.string.sync_data_with_ytm_account -> YouTubeSyncMasterKeywords
        titleRes == R.string.settings_picture_in_picture_title && !supportsPictureInPicture(context) ->
            keywordRes.filter { it == titleRes || it == R.string.settings_enable_pip }
        else -> keywordRes
    }
    return matches(displayTitle(context)) ||
        groupTitleRes?.let { matches(context.getString(it)) } == true ||
        keywords.any { (!isLandscape || it !in portraitOnlySettingsSearchLabels) && matches(context.getString(it)) }
}

@Composable
internal fun SettingsEntryResultRow(
    result: SettingsEntryTarget,
    surfaceTag: String,
    rowTag: String,
    modifier: Modifier = Modifier,
    searchCategoryId: String? = null,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    SettingsResultCard(testTag = surfaceTag, modifier = modifier) {
        OtherSettingsEntry(
            title = result.searchResultTitle(context),
            text = result.locationDescription(context, searchCategoryId),
            icon = result.parentCard(searchCategoryId).iconRes,
            modifier = Modifier.clip(uiRoundnessShape()).testTag(rowTag),
            onClick = onClick,
        )
    }
}

@Composable
internal fun SettingsCardResultRow(
    card: SettingsCardRegistryEntry,
    surfaceTag: String,
    rowTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val section = OrganizedSettingsCategories.first { it.id == card.categoryId() }
    SettingsResultCard(testTag = surfaceTag, modifier = modifier) {
        OtherSettingsEntry(
            title = card.displayTitle(LocalContext.current),
            text = listOfNotNull(
                stringResource(R.string.settings_title),
                stringResource(section.labelRes),
                card.groupTitleRes?.let { stringResource(it) },
            ).distinct().joinToString(" › "),
            icon = card.iconRes,
            modifier = Modifier.clip(uiRoundnessShape()).testTag(rowTag),
            onClick = onClick,
        )
    }
}

/** Shared compact surface for global and per-category search results. */
@Composable
internal fun SettingsResultCard(
    testTag: String,
    contentPadding: Dp = 10.dp,
    verticalPadding: Dp = 4.dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val containerColor = surfaceColor(colorPalette().background1)
    Column(modifier = modifier.fillMaxWidth()) {
        SettingsCardSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag(testTag),
            shape = uiRoundnessShape(),
            containerColor = containerColor,
            backgroundColor = colorPalette().background0,
            shadowColor = colorPalette().accent.copy(alpha = 0.2f),
            shadowElevation = 4.dp
        ) {
            SettingsCardContent(padding = contentPadding, verticalPadding = verticalPadding) {
                content()
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

internal fun LazyListScope.settingsCategorySearchResults(
    categoryId: String,
    exactPages: List<SettingsPageItem>,
    entries: List<SettingsEntryTarget>,
    otherPages: List<SettingsPageItem>,
    cards: List<SettingsCardRegistryEntry>,
    onPageSelected: (SettingsPageItem) -> Unit,
    onEntrySelected: (SettingsEntryTarget) -> Unit,
    onCardSelected: (SettingsCardRegistryEntry) -> Unit,
) {
    items(exactPages, key = { "page:${it.labelRes}" }, contentType = { "page" }) { item ->
        SettingsResultCard(testTag = "settings.category.result.page.${item.route}", modifier = Modifier.animateItem()) {
            GlobalPageItemRow(item, showSearchLocation = true, onItemSelected = { onPageSelected(item) })
        }
    }
    items(entries, key = { "entry:${it.id}" }, contentType = { "entry" }) { entry ->
        SettingsEntryResultRow(
            result = entry,
            surfaceTag = "settings.category.result.entry.${entry.id}",
            rowTag = "settings.category.entry.${entry.id}",
            modifier = Modifier.animateItem(),
            searchCategoryId = categoryId,
            onClick = { onEntrySelected(entry) },
        )
    }
    items(otherPages, key = { "page:${it.labelRes}" }, contentType = { "page" }) { item ->
        SettingsResultCard(testTag = "settings.category.result.page.${item.route}", modifier = Modifier.animateItem()) {
            GlobalPageItemRow(item, showSearchLocation = true, onItemSelected = { onPageSelected(item) })
        }
    }
    items(cards, key = { "result:${it.tab}:${it.titleRes}" }, contentType = { "card_result" }) { card ->
        SettingsCardResultRow(
            card = card,
            surfaceTag = "settings.category.result.card.${card.tab}.${card.titleRes}",
            modifier = Modifier.animateItem(),
            rowTag = "settings.category.card.${card.tab}.${card.titleRes}",
            onClick = { onCardSelected(card) },
        )
    }
}
