package app.n_zik.android.feature.home.screen.activity

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.QUICK_ACCESS_SIZE
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutMode
import app.n_zik.android.components.ui.screens.home.shortcuts.currentPin
import app.n_zik.android.components.ui.screens.home.shortcuts.forOwner
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.core.media.localHomeSection
import app.n_zik.android.data.metadata.displayTitle
import app.n_zik.android.design.dialog.common.frame.DialogActionList
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.glass.material.backgrounds.glassMoodCardBackground
import app.n_zik.android.design.glass.queue.glassNowPlayingRow
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.items.ArtistItem
import app.n_zik.android.design.items.ArtistItemPlaceholder
import app.n_zik.android.design.items.ExplicitBadge
import app.n_zik.android.design.items.SongText
import app.n_zik.android.design.items.clipMediaItem
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesOverlay
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.history.screen.activity.AdditionBadge
import app.n_zik.android.feature.history.screen.activity.HistoryActivity
import app.n_zik.android.feature.history.screen.activity.caption
import app.n_zik.android.feature.history.screen.activity.displaySourceTitle
import app.n_zik.android.feature.home.screen.feed.sections.HomeSectionTitle
import app.n_zik.android.feature.home.screen.feed.sections.homeItemInset
import app.n_zik.android.feature.home.screen.loading.ProgressiveShelfItem
import app.n_zik.android.feature.home.screen.playback.shortcutTracks
import app.n_zik.android.feature.home.screen.shortcuts.ShortcutCover
import app.n_zik.android.feature.home.screen.shortcuts.coverShape
import app.n_zik.android.feature.home.screen.shortcuts.rememberShortcutBadges
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.currentMediaItemIdAsState

internal val quickPicksRowHeight = Dimensions.itemsVerticalPadding * 9
internal val homeShelfCoverSize = 108.dp

internal fun HomeShortcut.isCurrentTrack(mediaId: String?) =
    (type == "track" || type == "episode") && id.isNotBlank() && id == mediaId

internal fun HomeShortcut.indicatorPlayer(player: Player?, mediaId: String?) =
    player?.takeIf { isCurrentTrack(mediaId) }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun QuickAccessSection(
    pool: List<HomeShortcut>,
    padding: PaddingValues,
    onOpen: (HomeShortcut) -> Unit,
    config: ShortcutConfig,
    onChange: (ShortcutConfig) -> Unit,
    onReplace: (String) -> Unit,
    owner: String? = null,
    onEdit: ((String?) -> Unit)? = null,
    trendingIds: Set<String> = emptySet(),
    parental: Boolean = false,
    disableScrollingText: Boolean = false,
) {
    val binder = LocalPlayerServiceBinder.current
    val preview = LocalThemePreview.current
    val generation = binder?.playerUpdateTrigger?.collectAsStateWithLifecycle(0, context = NzikDispatchers.DATA)?.value
    val player = remember(binder, generation, preview) { preview?.player ?: binder?.player }
    val currentMediaId = player?.currentMediaItemIdAsState(player)?.value
    val badges = rememberShortcutBadges(pool.take(QUICK_ACCESS_SIZE))
    val replace = stringResource(R.string.recommendations_replace_shortcut)
    val pending = remember(pool) { mutableStateOf<String?>(null) }
    val choosingSlot = remember(pool, config, owner) { mutableStateOf(false) }
    val shape = uiRoundnessShape()
    pool.take(QUICK_ACCESS_SIZE).firstOrNull { it.key == pending.value }?.let { shortcut ->
        QuickAccessDialog(
            shortcut, pool, config, owner, parental, replace, pending, choosingSlot, onChange, onReplace, onEdit,
        )
    }
    Column {
        HomeSectionTitle(
            title = stringResource(R.string.recommendations_quick_access),
            historySection = localHomeSection("quick_access"),
            onClick = onEdit?.let { edit -> { edit(null) } },
            settingsAction = true,
            tracks = if (pool.isEmpty()) null else suspend { shortcutTracks(pool.take(QUICK_ACCESS_SIZE), binder) },
        )
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = homeItemInset, vertical = Dimensions.itemsVerticalPadding),
            verticalArrangement = Arrangement.spacedBy(quickPicksRowHeight - Dimensions.thumbnails.song),
        ) {
            pool.take(QUICK_ACCESS_SIZE).chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { shortcut ->
                        key(shortcut.key) {
                            ProgressiveShelfItem(
                                id = shortcut.key,
                                modifier = Modifier.weight(1f),
                                placeholder = { QuickAccessPlaceholder() },
                            ) {
                                val cover = shortcut.coverShape()
                                val outline = remember(shape, cover) { ShortcutShape(shape, cover) }
                                val activePlayer = shortcut.indicatorPlayer(player, currentMediaId)
                                val palette = colorPalette()
                                val surface = if (activePlayer != null) Modifier.glassNowPlayingRow(
                                    backgroundColor = palette.background1,
                                    highlightColor = palette.accent.copy(alpha = palette.favoritesOverlay.alpha),
                                    shape = outline,
                                    insetBackground = true,
                                ) else Modifier.glassMoodCardBackground(
                                    backgroundColor = palette.background0,
                                    cardColor = palette.background1,
                                    shape = outline,
                                )
                                Box {
                                    // Only the background is clipped. Library badges extend past the artwork.
                                    Spacer(Modifier.matchParentSize().then(surface))
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .combinedClickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = shapedPressIndication(outline),
                                                onClick = { onOpen(shortcut) },
                                                onLongClickLabel = stringResource(R.string.home_shortcuts_edit),
                                                onLongClick = { pending.value = shortcut.key },
                                            ),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ShortcutCover(
                                            shortcut, cover, badges, shortcut.id in trendingIds, activePlayer,
                                            parental = parental,
                                        )
                                        val title = remember(shortcut.title) { shortcut.title.displayTitle() }
                                        Row(
                                            Modifier.weight(1f).padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (title.explicit) ExplicitBadge(
                                                palette.accent, Modifier.padding(end = 4.dp).size(18.dp),
                                                passive = true,
                                            )
                                            SongText(
                                                text = title.text,
                                                style = typography().xs.semiBold,
                                                modifier = Modifier.weight(1f).conditional(!disableScrollingText) {
                                                    basicMarquee(iterations = Int.MAX_VALUE)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun QuickAccessDialog(
    shortcut: HomeShortcut,
    pool: List<HomeShortcut>,
    config: ShortcutConfig,
    owner: String?,
    parental: Boolean,
    replace: String,
    pending: MutableState<String?>,
    choosingSlot: MutableState<Boolean>,
    onChange: (ShortcutConfig) -> Unit,
    onReplace: (String) -> Unit,
    onEdit: ((String?) -> Unit)?,
) {
    val defaultPin = config.isDefaultPin(shortcut)
    val pinned = config.mode != ShortcutMode.Automatic && config.pins.any { it.key == shortcut.key }
    val close = {
        pending.value = null
        choosingSlot.value = false
    }
    if (choosingSlot.value && config.dormantFull) {
        val known = pool.associateBy { it.key }
        DialogActionList(
            title = replace,
            onDismiss = close,
            actions = config.pins.mapIndexed { index, item ->
                val label = item.currentPin(known, owner)?.title
                    ?.takeIf { allowedTitle(it, parental) } ?: stringResource(R.string.common_unknown)
                DialogButton("${index + 1}. $label", {
                    onChange(config.pin(shortcut.forOwner(owner), item.key))
                    close()
                })
            },
        )
    } else DialogActionList(
        title = shortcut.title.displayTitle().plainLabel,
        onDismiss = close,
        actions = buildList {
            if (!pinned && !defaultPin && (config.dormantFull || config.pins.size < QUICK_ACCESS_SIZE)) {
                add(DialogButton(stringResource(R.string.home_shortcuts_pin), {
                    if (config.dormantFull && config.pins.none { it.key == shortcut.key }) {
                        choosingSlot.value = true
                    } else {
                        onChange(config.pin(shortcut.forOwner(owner)))
                        close()
                    }
                }))
            }
            if (!defaultPin) {
                add(DialogButton(replace, {
                    if (pinned) onEdit?.invoke(shortcut.key) else onReplace(shortcut.key)
                    close()
                }))
            }
            add(DialogButton(stringResource(R.string.home_shortcuts_hide), {
                onChange(config.remove(shortcut.key))
                close()
            }, danger = true))
            if (onEdit != null) {
                add(DialogButton(stringResource(R.string.home_shortcuts_edit), {
                    onEdit(null)
                    close()
                }))
            }
        },
    )
}

internal data class ShortcutShape(val background: Shape, val cover: Shape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val edge = with(density) { Dimensions.thumbnails.song.roundToPx().toFloat() }
            .coerceAtMost(minOf(size.width, size.height))
        val row = Path().apply { addOutline(background.createOutline(size, layoutDirection, density)) }
        val thumbnail = Path().apply {
            addOutline(cover.createOutline(Size(edge, edge), layoutDirection, density))
            val x = if (layoutDirection == LayoutDirection.Ltr) 0f else size.width - edge
            translate(Offset(x, (size.height - edge) / 2f))
        }
        return Outline.Generic(Path.combine(PathOperation.Union, row, thumbnail))
    }
}

@Composable
internal fun QuickAccessPlaceholder(modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxSize().clip(uiRoundnessShape()).shimmerEffect())
}

@Composable
internal fun HomeHistorySection(
    activities: List<HistoryActivity>,
    padding: PaddingValues,
    onShowAll: () -> Unit,
    onPlay: (Song) -> Unit,
    disableScrollingText: Boolean = false,
) {
    Column {
        HomeSectionTitle(
            title = stringResource(R.string.library_history_title),
            historySection = localHomeSection("history"),
            verticalPadding = 12.dp,
            onClick = onShowAll,
            tracks = { activities.take(12).flatMap { it.songs }.distinctBy { it.id }.map { it.asMediaItem.fromSurface(PlaybackSurface.History) } },
        )
        LazyRow(contentPadding = padding) {
            items(activities.take(12), key = { it.key }, contentType = { "history_activity" }) { activity ->
                val song = activity.songs.first()
                val source = if (activity.sourceType == "favorites") {
                    stringResource(R.string.library_favorites_title)
                } else activity.displaySourceTitle(LocalContext.current)
                val title = source ?: song.cleanTitle()
                val caption = activity.caption()
                val artist = activity.sourceType == "artist"
                val size = homeShelfCoverSize
                ProgressiveShelfItem(
                    id = activity.key,
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                    placeholder = {
                        if (artist) ArtistItemPlaceholder(size, alternative = true, showSubscribers = true,
                            title = title, subscribers = caption)
                        else AlbumItemPlaceholder(size, alternative = true, title = title,
                            metadata = listOf(caption), finalMetadataIsYear = false)
                    },
                ) {
                    val image = if (activity.added) song.thumbnailUrl else activity.sourceThumbnail ?: song.thumbnailUrl
                    val modifier = Modifier.clipMediaItem().clickable { onPlay(song) }
                    if (artist) ArtistItem(
                        thumbnailUrl = image, name = title, subscribersCount = caption,
                        thumbnailSizeDp = size,
                        alternative = true, disableScrollingText = disableScrollingText, modifier = modifier,
                    ) else AlbumItem(
                        thumbnailUrl = image, title = title, authors = caption, year = null,
                        thumbnailSizeDp = size, alternative = true,
                        showAuthors = true, disableScrollingText = disableScrollingText, modifier = modifier,
                        thumbnailOverlay = {
                            if (activity.added) Box(Modifier.fillMaxSize()) {
                                activity.AdditionBadge(Modifier.align(Alignment.BottomStart).padding(4.dp))
                            }
                        },
                    )
                }
            }
        }
    }
}
