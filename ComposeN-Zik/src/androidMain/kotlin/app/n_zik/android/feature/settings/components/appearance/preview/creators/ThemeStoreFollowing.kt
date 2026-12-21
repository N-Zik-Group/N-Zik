package app.n_zik.android.feature.settings.components.appearance.preview.creators

import java.text.Collator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import app.n_zik.android.R
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreEmptyMessage
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreAuthor
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.feature.settings.components.appearance.preview.store.matchesStoreSearchTerm
import app.n_zik.android.feature.settings.components.appearance.preview.store.storeAuthorSearchTerm
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile

internal fun LazyGridScope.themeStoreFollowing(
    query: () -> String,
    follows: List<StoreAuthor>,
    ownCreatorId: Long?,
    creatorDisplayNames: Map<Long, String>,
    creatorNameCollator: Collator,
    creators: List<CreatorProfile>,
    byAuthor: Map<Long, List<StoreTheme>>,
    catalog: ThemeStoreCatalog,
    creatorsPending: Boolean,
    verifiedIds: Set<Long>?,
    modifier: Modifier,
    emptyContentHeight: () -> Dp,
    toggleFollow: (StoreAuthor) -> Unit,
    publicationAlertsFor: (Long) -> Boolean,
    canSetPublicationAlerts: () -> Boolean,
    togglePublicationAlerts: (Long) -> Unit,
    onOpenCreator: (Long) -> Unit,
) {
    val term = storeAuthorSearchTerm(query())
    val visibleFollows = follows.filterNot { it.githubId == ownCreatorId }
    val matching = visibleFollows.filter { author ->
        author.login.matchesStoreSearchTerm(term) ||
            creatorDisplayNames[author.githubId]?.matchesStoreSearchTerm(term) == true
    }.sortedWith(compareBy(creatorNameCollator) { author ->
        creatorDisplayNames[author.githubId] ?: author.login
    })
    if (matching.isEmpty()) {
        item(key = "following-search-empty", span = { GridItemSpan(maxLineSpan) }) {
            Box(modifier.fillMaxWidth()) {
                if (term.isNotBlank()) {
                    SearchEmptyFeedback(query(), empty = true, loading = creatorsPending || forceLoadingShimmerPreview())
                    SearchEmptySpace(Modifier.heightIn(min = emptyContentHeight()))
                } else {
                    StoreEmptyMessage(R.string.theme_store_no_follows, Modifier.heightIn(min = emptyContentHeight()))
                }
            }
        }
    } else {
        items(matching, key = { "author:${it.githubId}" }, span = { GridItemSpan(maxLineSpan) }) { author ->
            val id = author.githubId
            Box(modifier.animateItem().fillMaxWidth()) {
                CreatorCard(
                    creators.firstOrNull { it.githubId == id }, byAuthor[id].orEmpty(), catalog,
                    followed = true,
                    official = verifiedIds?.contains(id) == true,
                    onFollow = toggleFollow,
                    publicationAlerts = publicationAlertsFor(id),
                    canSetPublicationAlerts = canSetPublicationAlerts(),
                    onTogglePublicationAlerts = { togglePublicationAlerts(id) },
                    fallbackAuthor = author,
                ) { onOpenCreator(id) }
            }
        }
    }
}
