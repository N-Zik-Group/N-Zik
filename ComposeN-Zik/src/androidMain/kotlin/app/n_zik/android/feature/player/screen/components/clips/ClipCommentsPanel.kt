package app.n_zik.android.feature.player.screen.components.clips

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.youtube.actions.rememberYouTubeActionState
import app.n_zik.android.design.collection.CollectionPageStatus
import app.n_zik.android.design.collection.CollectionRetryStatus
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.feedback.insetPressIndication
import app.n_zik.android.design.glass.controls.GlassDescriptionExpansion
import app.n_zik.android.design.glass.controls.PageTextButton
import app.n_zik.android.design.menu.MenuConstants
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.settings.dialog.shared.SettingsInputDialog
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.commands.YouTubeAction
import app.n_zik.innertube.requests.clips.ClipComment
import app.n_zik.innertube.requests.clips.ClipDiscussion
import app.n_zik.innertube.requests.clips.CommentAction
import app.n_zik.innertube.requests.clips.readDiscussion

@Composable
internal fun ClipCommentsPanel(videoId: String) {
    val offline by OfflineMode.rememberEnabled()
    val session = rememberYouTubeActionState()
    ClipSurface(R.string.clip_comments) {
        if (offline) CollectionPageStatus(contentPadding = PaddingValues(0.dp)) {
            CollectionRetryStatus(stringResource(R.string.common_load_failed_no_connection))
        }
        else if (session == null) ClipLoading()
        else key(videoId, session.account) {
            val account = session.account
            var interact by remember { mutableStateOf(false) }
            val active = account?.takeIf { interact || Innertube.useLoginForBrowse }
            Column(Modifier.fillMaxSize()) {
                if (account != null && active == null) {
                    ClipCommentButton(
                        label = stringResource(R.string.clip_comments_interact, account.channel),
                        onClick = { interact = true },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                key(active) { ClipDiscussionList(videoId, active) }
            }
        }
    }
}

private class DiscussionRequest(
    val parent: String? = null,
    val kind: CommentAction? = null,
    val entry: ClipComment? = null,
    val text: String = "",
)

@Composable
private fun ClipDiscussionList(videoId: String, account: YouTubeAction?) {
    var restart by remember { mutableIntStateOf(0) }
    val discussion = remember(restart) { DiscussionState() }
    val requests = discussion.requests
    val entries by discussion::entries
    val replies by discussion::replies
    val threads by discussion::threads
    val loading by discussion::loading
    val error by discussion::error
    val disabled by discussion::disabled
    val more by discussion::more
    var notice by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<ClipComment?>(null) }
    val drafts = remember { mutableMapOf<String?, String>() }

    LaunchedEffect(videoId, restart) {
        discussion.collect(videoId, account, drafts, { notice = it }) { restart++ }
    }

    val enabled = !loading && error == null
    val act: (CommentAction, ClipComment?) -> Unit = { kind, entry ->
        if (enabled) {
            if (kind == CommentAction.POST || kind == CommentAction.REPLY) {
                target = entry
                editing = true
            } else {
                requests.trySend(DiscussionRequest(kind = kind, entry = entry))
            }
        }
    }

    DialogPresence(visible = editing) {
        val title = if (target == null) R.string.clip_comments_post else R.string.clip_comments_reply
        SettingsInputDialog(
            title = stringResource(title, account?.channel.orEmpty()),
            initialValue = drafts[target?.id].orEmpty(),
            placeholder = target?.author.orEmpty(),
            isValid = { it.trim().length in 1..10_000 },
            onDismiss = { editing = false },
            onSetValue = { text ->
                drafts[target?.id] = text
                val kind = if (target == null) CommentAction.POST else CommentAction.REPLY
                requests.trySend(DiscussionRequest(kind = kind, entry = target, text = text))
            },
        ).apply {
            showDialog()
            Render()
        }
    }

    Column(Modifier.fillMaxSize()) {
        DiscussionHeader(discussion, notice, account, { restart++ }) { act(CommentAction.POST, null) }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = MenuConstants.CONTENT_BOTTOM_PADDING.dp),
        ) {
            entries.forEach { entry ->
                item(key = "comment:" + entry.id, contentType = "comment") {
                    CommentRow(entry, account != null, enabled, act)
                }
                items(
                    replies[entry.id].orEmpty(),
                    key = { "reply:" + entry.id + ":" + it.id },
                    contentType = { "reply" },
                ) { CommentRow(it, account != null, enabled, act, reply = true) }
                if (entry.id in threads) {
                    item(key = "more:" + entry.id, contentType = "replies") {
                        ClipCommentButton(
                            label = stringResource(R.string.clip_comments_replies),
                            onClick = { requests.trySend(DiscussionRequest(parent = entry.id)) },
                            enabled = enabled,
                            modifier = Modifier.padding(start = 32.dp),
                        )
                    }
                }
            }
            if (enabled && more) {
                item(key = "more", contentType = "status") {
                    CollectionRetryStatus(
                        onRetry = { requests.trySend(DiscussionRequest()) },
                        actionLabel = R.string.clip_comments_more,
                    )
                }
            } else if (enabled && !disabled && entries.isEmpty()) {
                item(key = "empty", contentType = "status") {
                    CollectionRetryStatus(stringResource(R.string.clip_comments_empty))
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.DiscussionHeader(
    discussion: DiscussionState,
    notice: Int?,
    account: YouTubeAction?,
    refresh: () -> Unit,
    post: () -> Unit,
) {
    notice?.let { CollectionRetryStatus(stringResource(it)) }
    val failure = discussion.error
    when {
        failure != null -> CollectionRetryStatus(
            stringResource(failure),
            onRetry = refresh,
            actionLabel = R.string.clip_comments_refresh,
        )
        discussion.loading -> ClipLoading()
        discussion.disabled -> CollectionRetryStatus(stringResource(R.string.clip_comments_disabled))
        discussion.postingAvailable && account != null -> ClipCommentButton(
            label = stringResource(R.string.clip_comments_post, account.channel),
            onClick = post,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

private class DiscussionState {
    val requests = Channel<DiscussionRequest>(Channel.RENDEZVOUS)
    var entries by mutableStateOf(emptyList<ClipComment>())
    var replies by mutableStateOf(emptyMap<String, List<ClipComment>>())
    var threads by mutableStateOf(emptySet<String>())
    var loading by mutableStateOf(true)
    var error by mutableStateOf<Int?>(null)
    var disabled by mutableStateOf(false)
    var more by mutableStateOf(false)
    var postingAvailable by mutableStateOf(false)

    suspend fun collect(
        videoId: String,
        account: YouTubeAction?,
        drafts: MutableMap<String?, String>,
        notice: (Int?) -> Unit,
        refresh: () -> Unit,
    ) {
        try {
            Innertube.readDiscussion(videoId, account) {
                var request = DiscussionRequest()
                while (true) {
                    val parent = request.parent
                    val kind = request.kind
                    if (kind != null) {
                        submit(this, request, kind, drafts, notice, refresh)
                        return@readDiscussion
                    }
                    loadPage(this, parent)
                    request = requests.receive()
                    loading = true
                    notice(null)
                }
            }
        } catch (failure: Exception) {
            error = clipError(failure)
            loading = false
        }
    }

    private suspend fun submit(
        discussion: ClipDiscussion,
        request: DiscussionRequest,
        kind: CommentAction,
        drafts: MutableMap<String?, String>,
        notice: (Int?) -> Unit,
        refresh: () -> Unit,
    ) {
        try {
            withContext(NzikDispatchers.DATA) { discussion.send(kind, request.entry, request.text) }
            if (request.text.isNotBlank()) drafts.remove(request.entry?.id)
            notice(R.string.clip_comments_confirmed)
            refresh()
        } catch (failure: Exception) {
            clipError(failure)
            error = R.string.clip_comments_uncertain
            loading = false
        }
    }

    private suspend fun loadPage(discussion: ClipDiscussion, parent: String?) {
        val page = withContext(NzikDispatchers.DATA) { discussion.load(parent) }
        if (parent == null) {
            entries = (entries + page.entries).distinctBy(ClipComment::id)
            disabled = page.disabled
            more = discussion.hasMore()
            postingAvailable = discussion.canPost
        } else {
            val children = (replies[parent].orEmpty() + page.entries).distinctBy(ClipComment::id)
            replies = replies + (parent to children)
        }
        threads = entries.map(ClipComment::id).filter { discussion.hasMore(it) }.toSet()
        loading = false
    }
}
@Composable
private fun CommentRow(
    entry: ClipComment,
    signedIn: Boolean,
    enabled: Boolean,
    act: (CommentAction, ClipComment) -> Unit,
    reply: Boolean = false,
) {
    Row(
        Modifier.fillMaxWidth().padding(
            start = MenuConstants.LIST_CONTENT_HORIZONTAL_PADDING.dp + if (reply) 32.dp else 0.dp,
            end = MenuConstants.LIST_CONTENT_HORIZONTAL_PADDING.dp,
            top = MenuConstants.LIST_CONTENT_TOP_PADDING.dp,
        ),
    ) {
        entry.avatarUrl?.let { url ->
            val shape = artistThumbnailShape()
            ImageCacheFactory.AsyncImage(
                thumbnailUrl = url,
                contentDescription = entry.author,
                modifier = Modifier.padding(end = 12.dp).size(36.dp).clip(shape),
                shape = shape,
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
            if (signedIn) FlowRow {
                entry.actions.forEach { action ->
                    val label = when (action) {
                        CommentAction.REPLY -> R.string.clip_comments_reply_button
                        CommentAction.LIKE -> R.string.clip_comments_like
                        CommentAction.DISLIKE -> R.string.clip_comments_dislike
                        CommentAction.UNLIKE -> R.string.clip_comments_unlike
                        CommentAction.UNDISLIKE -> R.string.clip_comments_undislike
                        CommentAction.POST -> return@forEach
                    }
                    ClipCommentButton(
                        label = stringResource(label),
                        onClick = { act(action, entry) },
                        enabled = enabled,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ClipCommentButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PageTextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = colorPalette().accent),
    ) { Text(label) }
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
