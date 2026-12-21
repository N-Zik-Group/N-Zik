package app.n_zik.android.ui.screens.player.components

import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.components.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.MenuConstants
import app.n_zik.android.components.menu.entries.ActionSettingEntry
import app.n_zik.android.components.menu.entries.MenuSectionTitle
import app.n_zik.android.components.menu.entries.ToggleSettingEntry
import app.n_zik.android.components.menu.entries.animatedMenuItem
import app.n_zik.android.components.menu.entries.menuEntryClick
import app.n_zik.android.components.menu.sheet.MenuFrame
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.settings.common.controls.SettingsEntryVisibility
import app.n_zik.android.components.tab.toolbar.Menu
import app.n_zik.android.components.ui.app.AppAppearanceMenu
import app.n_zik.android.components.ui.collection.CollectionPageStatus
import app.n_zik.android.components.ui.collection.CollectionRetryStatus
import app.n_zik.android.components.ui.loading.InlineLoader
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.listentogether.rememberListenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.ui.screens.info.VideoOrSongInfoScreen
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.core.settings.DEFAULT_VIDEO_SUBTITLE_SIZE
import app.n_zik.android.core.settings.autoHideVideoButtonsKey
import app.n_zik.android.core.settings.menuStyleKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.videoSubtitleBackgroundKey
import app.n_zik.android.core.settings.videoSubtitleSizeKey
import app.n_zik.android.core.settings.videoSubtitlesEnabledKey

@Composable
internal fun ClipSubtitle(clip: ClipSession, modifier: Modifier) {
    val enabled by rememberPreference(videoSubtitlesEnabledKey, false)
    if (!(clip.subtitles ?: enabled)) return
    val cue = clip.cues?.getOrNull(clip.cueIndex) ?: return
    val fontSize by rememberPreference(videoSubtitleSizeKey, DEFAULT_VIDEO_SUBTITLE_SIZE)
    val background by rememberPreference(videoSubtitleBackgroundKey, true)
    val size = fontSize.coerceIn(12, 32)
    Text(
        cue.text,
        modifier.padding(horizontal = 8.dp)
            .background(if (background) Color.Black.copy(alpha = 0.8f) else Color.Transparent)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        textAlign = TextAlign.Center,
        style = typography().s.copy(
            color = Color.White,
            fontSize = size.sp,
            lineHeight = (size + 4).sp,
            shadow = Shadow(color = Color.Black, blurRadius = 4f),
        ),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClipPanelHost(clip: ClipSession, binder: PlayerServiceModern.Binder?) {
    key(clip) {
        CompositionLocalProvider(LocalMenuState provides clip.menu, LocalPlayerServiceBinder provides binder) {
            AppAppearanceMenu(clip.menu, rememberModalBottomSheetState(skipPartiallyExpanded = false))
        }
    }
}

@Composable
internal fun ClipSurface(title: Int, content: @Composable () -> Unit) {
    MenuFrame(
        showDragHandle = true,
        title = stringResource(title),
        headerLeading = null,
        headerTrailing = null,
        drawSurface = true,
        headerContent = null,
        bodyHeader = null,
        emptyBody = null,
        bodyAlignment = Alignment.Start,
    ) {
        // A partially expanded sheet measures its content at the expanded height.
        val density = LocalDensity.current
        var visibleHeight by remember { mutableStateOf(androidx.compose.ui.unit.Dp.Infinity) }
        Box(Modifier.fillMaxSize().onGloballyPositioned { bounds ->
            val height = bounds.boundsInWindow().height
            if (height > 0) visibleHeight = with(density) { height.toDp() }
        }) {
            Box(Modifier.fillMaxWidth().heightIn(max = visibleHeight)) {
                content()
            }
        }
    }
}

@Composable
internal fun ClipOptions(clip: ClipSession, onOpenNerds: (() -> Unit)?) {
    val style = rememberPreference(menuStyleKey, MenuStyle.List)
    ClipOptionsMenu(clip, style, onOpenNerds).MenuComponent()
}

private class ClipOptionsMenu(
    private val clip: ClipSession,
    style: MutableState<MenuStyle>,
    private val onOpenNerds: (() -> Unit)?,
) : Menu {
    override val menuState get() = clip.menu
    override var menuStyle by style

    @Composable
    override fun MenuComponent() {
        if (menuStyle == MenuStyle.List) ListMenu() else GridMenu()
    }

    @Composable
    override fun ListMenu() {
        val captionsEnabled = captionsEnabled()
        ListMenu.Menu(title = stringResource(R.string.clip_menu)) {
            MenuSectionTitle(stringResource(R.string.common_information_title))
            Information()
            Comments()
            onOpenNerds?.let { Nerds(it) }
            MenuSectionTitle(stringResource(R.string.lyrics_display_section_title))
            Quality()
            Subtitles()
            SettingsEntryVisibility(visible = captionsEnabled) {
                Column(Modifier.padding(start = 25.dp)) {
                    SettingsEntryVisibility(visible = hasTracks()) { CaptionLanguage() }
                    SettingsEntryVisibility(visible = canTranslate()) { CaptionTranslation() }
                    CaptionFeedback()
                }
            }
            Transcript()
            AutoHide()
        }
    }

    @Composable
    override fun GridMenu() {
        val captionsEnabled = captionsEnabled()
        GridMenu.Menu(title = stringResource(R.string.clip_menu)) {
            animatedMenuItem(R.string.common_information_title, fullWidth = true) {
                MenuSectionTitle(stringResource(R.string.common_information_title))
            }
            animatedMenuItem(R.drawable.information) { Information() }
            animatedMenuItem(R.string.clip_comments) { Comments() }
            onOpenNerds?.let { open ->
                animatedMenuItem(R.string.player_action_show_stats_for_nerds) { Nerds(open) }
            }
            animatedMenuItem(R.string.lyrics_display_section_title, fullWidth = true) {
                MenuSectionTitle(stringResource(R.string.lyrics_display_section_title))
            }
            animatedMenuItem(R.string.clip_quality) { Quality() }
            animatedMenuItem(R.string.clip_subtitles) { Subtitles() }
            if (captionsEnabled && hasTracks()) animatedMenuItem(R.string.clip_caption_track) { CaptionLanguage() }
            if (captionsEnabled && canTranslate()) animatedMenuItem(R.string.common_translation_title) { CaptionTranslation() }
            animatedMenuItem(R.string.clip_transcript) { Transcript() }
            animatedMenuItem(R.string.video_auto_hide_buttons_title) { AutoHide() }
        }
    }

    @Composable
    private fun Quality() {
        var open by remember { mutableStateOf(false) }
        val stream = clip.stream
        val title = stringResource(R.string.clip_quality)
        val height = stream.selectedHeight?.let { stringResource(R.string.clip_quality_height, it) }
        val status = when {
            clip.qualityError -> stringResource(R.string.clip_quality_error)
            stream.availableHeights.isEmpty() -> stringResource(R.string.clip_quality_empty)
            clip.applied == 0 -> listOfNotNull(stringResource(R.string.audio_quality_automatic), height).joinToString(" · ")
            else -> height
        }
        if (clip.changing) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { InlineLoader(size = 40.dp) }
            return
        }
        ActionSettingEntry(title, R.drawable.video, stream.availableHeights.isNotEmpty(), status) {
            open = true
        }
        AboveMenuDialogPresence(menuState, visible = open) {
            ValueSelectorDialog(
                onDismiss = { open = false },
                title = title,
                selectedValue = if (clip.applied == 0) 0 else stream.selectedHeight ?: clip.applied,
                values = listOf(0) + stream.availableHeights,
                onValueSelected = clip::requestQuality,
                valueText = { if (it == 0) stringResource(R.string.audio_quality_automatic)
                    else stringResource(R.string.clip_quality_height, it) },
            )
        }
    }

    @Composable
    private fun AutoHide() {
        var enabled by rememberPreference(autoHideVideoButtonsKey, true)
        ToggleSettingEntry(stringResource(R.string.video_auto_hide_buttons_title), R.drawable.menu, enabled, { enabled = it })
    }

    @Composable
    private fun captionsEnabled(): Boolean {
        val enabled by rememberPreference(videoSubtitlesEnabledKey, false)
        return clip.subtitles ?: enabled
    }

    @Composable
    private fun Subtitles() {
        val checked = captionsEnabled()
        ToggleSettingEntry(
            title = stringResource(R.string.clip_subtitles),
            icon = R.drawable.song_lyrics,
            isChecked = checked,
            onCheckedChange = { clip.subtitles = it },
        )
        if (menuStyle == MenuStyle.Grid) {
            SettingsEntryVisibility(visible = checked) { CaptionFeedback() }
        }
    }

    @Composable
    private fun CaptionFeedback() {
        SettingsEntryVisibility(visible = clip.cueError != null || clip.cues.isNullOrEmpty()) {
            CueStatus(clip)
        }
    }

    private fun hasTracks() = !clip.captions?.tracks.isNullOrEmpty()
    private fun canTranslate() = hasTracks() && !clip.captions?.translations.isNullOrEmpty()

    @Composable
    private fun CaptionLanguage() {
        val captions = clip.captions ?: return
        val tracks = captions.tracks.associate { it.id to it.label }
        val automatic = stringResource(R.string.video_subtitle_auto)
        val auto = if (clip.trackId == null) {
            listOfNotNull(automatic, tracks[captions.selected.orEmpty()]).joinToString(" · ")
        } else automatic
        CaptionSelector(stringResource(R.string.clip_caption_track), auto, tracks, clip.trackId) { id ->
            clip.trackId = id
            clip.translation = null
        }
    }

    @Composable
    private fun CaptionTranslation() {
        val captions = clip.captions ?: return
        CaptionSelector(
            stringResource(R.string.common_translation_title), stringResource(R.string.common_state_off),
            captions.translations, clip.translation,
        ) { clip.translation = it }
    }

    @Composable
    private fun CaptionSelector(
        title: String, default: String, choices: Map<String, String>, selected: String?, choose: (String?) -> Unit,
    ) {
        var open by remember { mutableStateOf(false) }
        val entries = mapOf("" to default) + choices
        ActionSettingEntry(title, R.drawable.globe, subtitle = entries[selected.orEmpty()]) { open = true }
        AboveMenuDialogPresence(menuState, visible = open) {
            ValueSelectorDialog(
                onDismiss = { open = false },
                title = title,
                selectedValue = selected.orEmpty(),
                values = entries.keys.toList(),
                onValueSelected = { choose(it.takeIf(String::isNotEmpty)) },
                valueText = { entries.getValue(it) },
            )
        }
    }

    @Composable
    private fun Transcript() {
        ActionSettingEntry(stringResource(R.string.clip_transcript), R.drawable.text) {
            menuState.display {
                DisposableEffect(clip) {
                    clip.transcriptVisible = true
                    onDispose { clip.transcriptVisible = false }
                }
                ClipSurface(R.string.clip_transcript) { ClipTranscript(clip, LocalPlayerServiceBinder.current?.player) }
            }
        }
    }

    @Composable
    private fun Information() {
        ActionSettingEntry(stringResource(R.string.common_information_title), R.drawable.information) {
            val id = clip.stream.videoId
            menuState.display {
                VideoOrSongInfoScreen(
                    videoId = id,
                    songThumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                    onNavigateUp = menuState::pop,
                    onClose = menuState::hide,
                )
            }
        }
    }

    @Composable
    private fun Nerds(open: () -> Unit) {
        ActionSettingEntry(stringResource(R.string.player_action_show_stats_for_nerds), R.drawable.bugs) {
            menuState.hide()
            open()
        }
    }

    @Composable
    private fun Comments() {
        ActionSettingEntry(stringResource(R.string.clip_comments), R.drawable.text) {
            menuState.display { ClipCommentsPanel(clip.stream.videoId) }
        }
    }
}

@Composable
internal fun ClipLoading() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        InlineLoader(size = 48.dp)
    }
}

@Composable
private fun CueStatus(clip: ClipSession) {
    val error = clip.cueError
    when {
        error != null -> CollectionRetryStatus(stringResource(error), onRetry = { clip.retry++ })
        clip.cues == null -> ClipLoading()
        clip.cues.isNullOrEmpty() -> CollectionRetryStatus(stringResource(R.string.clip_no_captions))
    }
}

@Composable
private fun ClipTranscript(clip: ClipSession, audio: Player?) {
    val cues = clip.cues
    if (cues.isNullOrEmpty() || clip.cueError != null) {
        CollectionPageStatus(contentPadding = PaddingValues(0.dp)) { CueStatus(clip) }
        return
    }
    val locked = rememberListenTogetherGuestLock()
    val list = rememberLazyListState(initialFirstVisibleItemIndex = clip.cueIndex.coerceAtLeast(0))
    LazyColumn(
        Modifier.fillMaxSize(), state = list,
        contentPadding = PaddingValues(
            top = MenuConstants.LIST_CONTENT_TOP_PADDING.dp,
            bottom = MenuConstants.CONTENT_BOTTOM_PADDING.dp,
        ),
    ) {
        itemsIndexed(cues, key = { index, _ -> index }, contentType = { _, _ -> "cue" }) { index, cue ->
            val seconds = cue.startMs / 1000
            val timestamp = String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
            val shape = uiRoundnessShape()
            val active = index == clip.cueIndex
            val label = "$timestamp  ${cue.text}"
            Text(
                text = label,
                color = if (active) colorPalette().accent else colorPalette().text,
                style = typography().s,
                modifier = Modifier.fillMaxWidth().clip(shape)
                    .semantics { selected = active }
                    .menuEntryClick(
                        shape = shape,
                        enabled = !locked && audio != null,
                        onClick = {
                            if (audio != null && audio.currentMediaItem?.mediaId == clip.mediaId) {
                                audio.seekTo(clip.stream.positionForVideo(cue.startMs))
                            }
                        },
                        onLongClick = null,
                        information = label,
                    )
                    .padding(horizontal = MenuConstants.LIST_CONTENT_HORIZONTAL_PADDING.dp, vertical = 12.dp),
            )
        }
    }
}
