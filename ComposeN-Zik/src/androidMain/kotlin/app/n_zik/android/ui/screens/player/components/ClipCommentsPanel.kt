package app.n_zik.android.ui.screens.player.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import app.n_zik.android.artistThumbnailShape
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.components.ui.insetPressIndication
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.components.glass.GlassDescriptionExpansion
import app.n_zik.android.colorPalette
import app.n_zik.android.components.menu.MenuConstants
import app.n_zik.android.components.ui.screens.CollectionPageStatus
import app.n_zik.android.components.ui.screens.CollectionRetryStatus
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.typography
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.ClipComment
import app.n_zik.innertube.requests.ClipComments
import app.n_zik.innertube.requests.readDiscussion

@Composable
internal fun ClipCommentsPanel(videoId: String) {
    val offline by OfflineMode.rememberEnabled()
    ClipSurface(R.string.clip_comments) {
        if (offline) CollectionPageStatus(contentPadding = PaddingValues(0.dp)) {
            CollectionRetryStatus(stringResource(R.string.common_load_failed_no_connection))
        }
        else key(videoId) { ClipDiscussionList(videoId) }
    }
}

@Composable
private fun ClipDiscussionList(videoId: String) {
    val requests = remember { Channel<Unit>(Channel.RENDEZVOUS) }
    var restart by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf(emptyList<ClipComment>()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<Int?>(null) }
    var disabled by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    LaunchedEffect(videoId, restart) {
        loading = true
        error = null
        try {
            withContext(NzikDispatchers.DATA) {
                Innertube.readDiscussion(videoId) {
                    var previous: ClipComments? = null
                    val seen = mutableSetOf<String>()
                    while (true) {
                        try {
                            val page = load(previous)
                            check(page.videoId == videoId)
                            entries = (entries + page.entries).distinctBy(ClipComment::id)
                            disabled = page.disabled
                            more = page.continuation?.let(seen::add) == true
                            previous = page
                        } catch (failure: Exception) {
                            error = clipError(failure)
                        }
                        loading = false
                        if (!more && error == null) break
                        requests.receive()
                        loading = true
                        error = null
                    }
                }
            }
        } catch (failure: Exception) {
            error = clipError(failure)
            loading = false
        }
    }
    @Composable
    fun Status() {
        val failure = error
        when {
            loading -> ClipLoading()
            failure != null -> CollectionRetryStatus(stringResource(failure), onRetry = {
                if (!requests.trySend(Unit).isSuccess) restart++
            })
            more -> CollectionRetryStatus(
                onRetry = { requests.trySend(Unit) },
                actionLabel = R.string.clip_comments_more,
            )
            disabled -> CollectionRetryStatus(stringResource(R.string.clip_comments_disabled))
            entries.isEmpty() -> CollectionRetryStatus(stringResource(R.string.clip_comments_empty))
        }
    }
    // A keyed loading footer would anchor the list below newly inserted comments.
    if (entries.isEmpty()) {
        CollectionPageStatus(contentPadding = PaddingValues(0.dp)) { Status() }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = MenuConstants.CONTENT_BOTTOM_PADDING.dp),
    ) {
        items(entries, key = { it.id }, contentType = { "comment" }) { entry ->
            Row(Modifier.fillMaxWidth().padding(horizontal = MenuConstants.LIST_CONTENT_HORIZONTAL_PADDING.dp, vertical = MenuConstants.LIST_CONTENT_TOP_PADDING.dp)) {
                entry.avatarUrl?.let { url ->
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(end = 12.dp).size(36.dp).clip(artistThumbnailShape()),
                    )
                }
                Column {
                    Text(
                        entry.author,
                        modifier = Modifier.padding(horizontal = MenuConstants.CONTENT_HORIZONTAL_PADDING.dp),
                        style = typography().xs,
                        color = colorPalette().textSecondary,
                    )
                    ClipCommentBody(entry.text)
                }
            }
        }
        item(contentType = "status") { Status() }
    }
}

@Composable
internal fun ClipCommentBody(text: String) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    var truncated by remember(text) { mutableStateOf(false) }
    val toggle = { expanded = !expanded }
    val shape = uiRoundnessShape()
    Column(
        Modifier.fillMaxWidth().animateContentSize()
            .clip(shape)
            .clickable(
                interactionSource = null,
                indication = insetPressIndication(shape),
                enabled = expanded || truncated,
                onClick = toggle,
            )
            .padding(horizontal = MenuConstants.CONTENT_HORIZONTAL_PADDING.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = typography().s,
            color = colorPalette().text,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) truncated = it.hasVisualOverflow },
        )
        if (expanded || truncated) {
            GlassDescriptionExpansion(
                label = stringResource(if (expanded) R.string.common_action_show_less else R.string.common_action_show_more),
                onClick = toggle,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}
