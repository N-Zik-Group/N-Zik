package app.n_zik.android.feature.notifications.screen

import android.app.Notification
import android.text.format.DateUtils
import android.app.NotificationManager
import android.app.PendingIntent
import android.service.notification.StatusBarNotification
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.loading.shimmerMotionEnabled
import app.n_zik.android.design.swipe.NzikSwipeActionBox
import app.n_zik.android.design.swipe.swipeActionThreshold
import app.n_zik.android.app.navigation.policy.LocalRevealScaffold
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.loading.ShimmerRows
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers

internal fun List<StatusBarNotification>.inboxEntries() = filter {
    val channel = it.notification.channelId
    val playbackChannel = PlayerServiceModern.NotificationChannelId
    it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 &&
        it.notification.category != Notification.CATEGORY_TRANSPORT &&
        channel != playbackChannel && channel?.startsWith("${playbackChannel}_") != true
}.sortedByDescending { it.postTime }

@OptIn(ExperimentalFoundationApi::class)
private fun LazyItemScope.inboxModifier(motion: Boolean, rowFade: ShimmerRows, revealing: Boolean): Modifier =
    if (!motion) Modifier else rowFade.modifier(0).animateItem(
        fadeInSpec = if (revealing) null else tween(240),
        fadeOutSpec = tween(200),
    )

internal const val InboxPreferences = "notification_inbox"
internal const val InboxReadKey = "read"
internal fun StatusBarNotification.inboxIdentity() = "$key:$postTime"

@OptIn(
    androidx.compose.animation.ExperimentalAnimationApi::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.ui.text.ExperimentalTextApi::class,
)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun NotificationsScreen(navController: NavController) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    val preferences = remember(context) { context.getSharedPreferences(InboxPreferences, 0) }
    var entries by remember(manager) { mutableStateOf(emptyList<StatusBarNotification>()) }
    var loading by remember(manager) { mutableStateOf(true) }
    var read by remember(preferences) { mutableStateOf(preferences.getStringSet(InboxReadKey, emptySet()).orEmpty()) }
    fun identity(entry: StatusBarNotification) = entry.inboxIdentity()
    LaunchedEffect(manager, preferences) {
        val initial = withContext(NzikDispatchers.DATA) { manager.activeNotifications.toList().inboxEntries() }
        val visible = initial.map(::identity).toSet()
        entries = initial
        loading = false
        read = visible
        preferences.edit().putStringSet(InboxReadKey, read).apply()
    }
    fun sendAction(entry: StatusBarNotification, intent: PendingIntent, opensNotification: Boolean) {
        sendInboxAction(manager, entry, intent, opensNotification) {
            read = read + identity(entry)
            preferences.edit().putStringSet(InboxReadKey, read).apply()
        }
        entries = manager.activeNotifications.toList().inboxEntries()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(manager, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                if (!loading) {
                    entries = withContext(NzikDispatchers.DATA) { manager.activeNotifications.toList().inboxEntries() }
                }
                delay(1_000)
            }
        }
    }

    val floating = NavigationBarPosition.BottomFloating.isCurrent()
    val revealScaffold = LocalRevealScaffold.current
    val bottom = Dimensions.navBarBottomPadding(floating) + if (floating) 10.dp else 15.dp
    val title = stringResource(R.string.notification_inbox_title)
    val showShimmer = loading && entries.isEmpty() || forceLoadingShimmerPreview()
    val rowFade = rememberShimmerRows(showShimmer && entries.isEmpty(), count = 0)
    val motion = shimmerMotionEnabled()
    val revealing = rowFade.revealing
    Skeleton(navController = navController, topInsetHandledByContent = true,
        capturePageGlassBackdrop = false,
        navBarContent = { item -> item(0, title, R.drawable.notification2) }) { _ ->
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = bottom))) {
                item(key = "notification-header", contentType = "header") {
                    HeaderWithIcon(title = title, iconId = R.drawable.notification2, enabled = false, modifier = Modifier, onClick = {})
                }
                if (showShimmer && entries.isEmpty()) {
                    items(4, key = { "notification_loading_$it" }, contentType = { "placeholder" }) {
                        LazyShimmer(rowFade) {
                            NotificationEntryCard(
                                title = title,
                                expanded = false,
                                description = stringResource(R.string.notification_inbox_empty),
                                shimmer = true,
                                headerAction = { MeasuredMetadataPlaceholder("00", typography().xxs, maxLines = 1) },
                                content = {},
                            )
                        }
                    }
                } else if (entries.isNotEmpty()) {
                    items(entries, key = { it.key }, contentType = { "notification" }) { entry ->
                        InboxEntry(
                            entry = entry,
                            title = title,
                            isRead = identity(entry) in read,
                            showShimmer = showShimmer,
                            modifier = inboxModifier(motion, rowFade, revealing),
                            sendAction = { intent, opens -> sendAction(entry, intent, opens) },
                            onDismiss = {
                                if (entry.isClearable) {
                                    manager.cancel(entry.tag, entry.id)
                                    entries = entries.filterNot { it.key == entry.key }
                                    read = read - identity(entry)
                                    preferences.edit().putStringSet(InboxReadKey, read).apply()
                                }
                            },
                        )
                    }
                    if (entries.any { it.isClearable }) item(key = "notification-inbox-clear", contentType = "clear") {
                        ButtonRow(
                            buttons = listOf(DialogButton(stringResource(R.string.notification_inbox_clear_all), {
                                val clearable = entries.filter { it.isClearable }
                                clearable.forEach { manager.cancel(it.tag, it.id) }
                                entries = entries.filterNot { it.isClearable }
                                read = read - clearable.map(::identity).toSet()
                                preferences.edit().putStringSet(InboxReadKey, read).apply()
                                revealScaffold()
                            }, enabled = !showShimmer)),
                            modifier = inboxModifier(motion, rowFade, revealing)
                                .padding(vertical = 8.dp),
                        )
                    }
                }
            }
            InboxEmptyState(
                modifier = rowFade.modifier(0).align(Alignment.Center),
                showShimmer = showShimmer,
                empty = entries.isEmpty(),
                motion = motion,
                revealing = revealing,
            )
        }
    }
}

private fun sendInboxAction(
    manager: NotificationManager,
    entry: StatusBarNotification,
    intent: PendingIntent,
    opensNotification: Boolean,
    markRead: () -> Unit,
) {
    try {
        intent.send()
    } catch (_: PendingIntent.CanceledException) {
        return
    }
    markRead()
    if (opensNotification && entry.notification.flags and Notification.FLAG_AUTO_CANCEL != 0) {
        manager.cancel(entry.tag, entry.id)
    }
}

@Composable
private fun InboxEmptyState(
    modifier: Modifier,
    showShimmer: Boolean,
    empty: Boolean,
    motion: Boolean,
    revealing: Boolean,
) {
    AnimatedVisibility(
        visible = !showShimmer && empty,
        modifier = modifier,
        enter = if (motion && !revealing) fadeIn(tween(200, delayMillis = 200)) else EnterTransition.None,
        exit = if (motion && !showShimmer) fadeOut(tween(120)) else ExitTransition.None,
    ) {
        SettingsDescription(text = stringResource(R.string.notification_inbox_empty))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InboxEntry(
    entry: StatusBarNotification,
    title: String,
    isRead: Boolean,
    showShimmer: Boolean,
    modifier: Modifier,
    sendAction: (PendingIntent, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val extras = entry.notification.extras
    val message = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
    val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
    val previewText = listOf(message, subText).filter(String::isNotBlank).distinct().joinToString("\n")
    val detail = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString() ?: message
    val notificationTitle = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString().takeUnless { it.isNullOrBlank() }
        ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
    var expanded by remember(entry.key) { mutableStateOf(false) }
    val expand: () -> Unit = { expanded = !expanded }
    val extraLines = buildList {
        add(subText)
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty().forEach { add(it.toString()) }
        extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.let(::add)
    }.filter { it.isNotBlank() && it != message && it != detail }.distinct()
    val swipeState = rememberSwipeToDismissBoxState(positionalThreshold = ::swipeActionThreshold)
    val age = DateUtils.getRelativeTimeSpanString(
        entry.postTime, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
    NzikSwipeActionBox(
        shape = uiRoundnessShape(),
        color = colorPalette().background1,
        restingColor = Color.Transparent,
        revealModifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        state = swipeState,
        modifier = modifier,
        enableDismissFromStartToEnd = entry.isClearable && !showShimmer,
        enableDismissFromEndToStart = entry.isClearable && !showShimmer,
        icon = {
            Icon(painterResource(R.drawable.trash), contentDescription = null, tint = colorPalette().red)
        },
        onDismiss = { onDismiss() },
    ) {
        NotificationEntryCard(
            title = notificationTitle.ifBlank { title },
            isRead = isRead,
            expanded = expanded,
            onHeaderClick = if (showShimmer) null else expand,
            description = previewText.takeUnless { expanded },
            shimmer = showShimmer,
            headerAction = {
                ShimmerSlot(
                    loading = showShimmer,
                    placeholder = { MeasuredMetadataPlaceholder(age, typography().xxs, maxLines = 1) },
                ) {
                    BasicText(age, style = typography().xxs.copy(color = colorPalette().textSecondary))
                }
            },
            content = {
                if (message.isNotBlank()) {
                    NotificationDetailLine(message, showShimmer, Modifier.padding(start = 44.dp))
                }
                if (detail.isNotBlank() && detail != message) {
                    NotificationDetailLine(detail, showShimmer, Modifier.padding(start = 44.dp, top = 4.dp))
                }
                extraLines.forEach { line ->
                    NotificationDetailLine(line, showShimmer, Modifier.padding(start = 44.dp, top = 4.dp))
                }
                InboxProgress(entry.notification)
                InboxActions(entry, showShimmer, sendAction)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InboxProgress(notification: Notification) {
    val extras = notification.extras
    val progressMax = extras.getInt(Notification.EXTRA_PROGRESS_MAX)
    val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
    if (indeterminate || progressMax > 0) {
        val progressModifier = Modifier.fillMaxWidth().padding(start = 44.dp, top = 8.dp).height(8.dp)
        if (indeterminate) {
            LinearWavyProgressIndicator(modifier = progressModifier, color = colorPalette().accent, trackColor = colorPalette().background2)
        } else {
            val progress = extras.getInt(Notification.EXTRA_PROGRESS).coerceIn(0, progressMax)
            LinearWavyProgressIndicator(progress = { progress.toFloat() / progressMax },
                modifier = progressModifier, color = colorPalette().accent, trackColor = colorPalette().background2)
        }
    }
}

@Composable
private fun InboxActions(
    entry: StatusBarNotification,
    showShimmer: Boolean,
    sendAction: (PendingIntent, Boolean) -> Unit,
) {
    val destination = entry.notification.contentIntent
    val actions = entry.notification.actions.orEmpty().filter {
        it.actionIntent != null && it.remoteInputs.isNullOrEmpty()
    }
    val buttons = buildList {
        if (destination != null && actions.none { it.actionIntent == destination }) {
            add(DialogButton(stringResource(R.string.notification_inbox_open), {
                sendAction(destination, true)
            }, enabled = !showShimmer))
        }
        actions.forEach { action ->
            val actionIntent = action.actionIntent ?: return@forEach
            add(DialogButton(action.title.toString(), {
                sendAction(actionIntent, false)
            }, enabled = !showShimmer))
        }
    }
    if (buttons.isNotEmpty()) {
        ButtonRow(buttons, Modifier.padding(top = 8.dp))
    }
}

@Composable
internal fun NotificationEntryCard(
    title: String,
    expanded: Boolean,
    description: String?,
    shimmer: Boolean,
    isRead: Boolean = false,
    onHeaderClick: (() -> Unit)? = null,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    SettingsSectionCard(
        title = title,
        icon = R.drawable.notification2,
        content = content,
        description = description,
        expanded = expanded,
        onHeaderClick = onHeaderClick,
        headerModifier = if (isRead) Modifier.alpha(0.7f) else Modifier,
        headerAction = headerAction,
        shimmerHeader = shimmer,
    )
}

@Composable
private fun NotificationDetailLine(text: String, shimmer: Boolean, modifier: Modifier) {
    val style = typography().s.copy(color = colorPalette().textSecondary)
    ShimmerSlot(
        loading = shimmer,
        placeholder = { MeasuredMetadataPlaceholder(text, style, modifier) },
    ) {
        BasicText(text, style = style, modifier = modifier)
    }
}
