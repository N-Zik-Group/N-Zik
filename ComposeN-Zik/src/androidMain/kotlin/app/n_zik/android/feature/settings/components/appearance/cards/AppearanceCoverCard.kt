package app.n_zik.android.feature.settings.components.appearance.cards

import kotlin.math.round
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.data.settings.DEFAULT_HOLD_TO_SPEED_UP_RATE
import app.n_zik.android.data.settings.DEFAULT_THUMBNAIL_SIZE_DP
import app.n_zik.android.data.settings.HOLD_TO_SPEED_UP_RATE_RANGE
import app.n_zik.android.data.settings.carouselKey
import app.n_zik.android.data.settings.carouselSizeKey
import app.n_zik.android.data.settings.coverThumbnailAnimationKey
import app.n_zik.android.data.settings.cropVideoThumbnailsKey
import app.n_zik.android.data.settings.expandedplayerKey
import app.n_zik.android.data.settings.expandedplayertoggleKey
import app.n_zik.android.data.settings.fadingedgeKey
import app.n_zik.android.data.settings.holdToSpeedUpKey
import app.n_zik.android.data.settings.holdToSpeedUpRateKey
import app.n_zik.android.data.settings.noblurKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showCoverThumbnailAnimationKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.swipeAnimationsNoThumbnailKey
import app.n_zik.android.data.settings.thumbnailRoundnessDpKey
import app.n_zik.android.data.settings.thumbnailSizeDpKey
import app.n_zik.android.data.settings.thumbnailpauseKey
import app.n_zik.android.design.styling.BoundedCornerSize
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.theme.options.AnimatedGradient
import app.n_zik.android.design.theme.options.CarouselSize
import app.n_zik.android.design.theme.options.SwipeAnimationNoThumbnail
import app.n_zik.android.design.theme.options.ThumbnailCoverType
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.player.components.actions.resolvePlayerActionBarTopSlots
import app.n_zik.android.feature.player.components.layout.rememberPlayerLandscapeArtworkSize
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SliderSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

private val ArtworkLabels = intArrayOf(
    R.string.settings_player_artwork_section_title,
    R.string.settings_player_artwork_visible_label,
    R.string.player_artwork_hidden_swipe_animation,
    R.string.settings_transition_slide_vertical,
    R.string.settings_transition_fade,
    R.string.settings_transition_scale,
    R.string.settings_player_artwork_carousel_label,
    R.string.player_artwork_transition_circular,
    R.string.settings_player_artwork_fading_edge_label,
    R.string.settings_player_expanded_artwork_size_label,
    R.string.settings_player_artwork_shrink_when_paused_label,
    R.string.settings_player_artwork_animation_enabled_label,
    R.string.settings_player_artwork_animation_style_label,
    R.string.player_thumbnail_size,
    R.string.settings_player_background_blur_disabled_without_lyrics_label,
)

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun AppearanceCoverCard(search: Search) {
    val showthumbnailState = rememberPreference(showthumbnailKey, true)
    val expandedPlayer by rememberPreference(expandedplayerKey, false)
    val thumbnailSizeDpState = rememberPreference(thumbnailSizeDpKey, DEFAULT_THUMBNAIL_SIZE_DP)
    val thumbnailSizeLDpState = rememberPlayerLandscapeArtworkSize()
    val expandedPlayerButton by rememberPreference(expandedplayertoggleKey, false)
    val topSlots by rememberPreference(playerActionBarTopSlotsKey, "")
    val canExpandPlayer = expandedPlayer || expandedPlayerButton ||
        "expanded_player" in resolvePlayerActionBarTopSlots(topSlots)
    val thumbnailRoundnessDpState = rememberPreference(thumbnailRoundnessDpKey, 12f)
    val playerBackgroundColorsState = rememberPreference(
        playerBackgroundColorsKey,
        PlayerBackgroundColors.AnimatedGradient
    )
    val thumbnailpauseState = rememberPreference(thumbnailpauseKey, true)
    val cropVideoThumbnailsState = rememberPreference(cropVideoThumbnailsKey, true)
    val holdToSpeedUpState = rememberPreference(holdToSpeedUpKey, false)
    val holdToSpeedUpRateState = rememberPreference(holdToSpeedUpRateKey, DEFAULT_HOLD_TO_SPEED_UP_RATE)
    val playerTypeState = rememberPreference(playerTypeKey, PlayerType.Essential)
    val noblurState = rememberPreference(noblurKey, true)
    val fadingedgeState = rememberPreference(fadingedgeKey, false)
    val carouselState = rememberPreference(carouselKey, true)
    val carouselSizeState = rememberPreference(carouselSizeKey, CarouselSize.Biggest)
    val showCoverThumbnailAnimationState = rememberPreference(showCoverThumbnailAnimationKey, false)
    val coverThumbnailAnimationState = rememberPreference(coverThumbnailAnimationKey, ThumbnailCoverType.Vinyl)
    val swipeAnimationNoThumbnailState = rememberPreference(swipeAnimationsNoThumbnailKey, SwipeAnimationNoThumbnail.Sliding)
    val matchesArtwork = search.matchesSetting(ArtworkLabels)
    val matchesVisibility = stringResource(R.string.settings_hide_media_label).contains(search.inputValue, true) ||
        stringResource(R.string.settings_hide_media_description).contains(search.inputValue, true)
    val matchesVideoCrop = search.matchesSetting(R.string.settings_player_crop_video_artwork_label)
    val holdToSpeedUpTitle = stringResource(R.string.player_artwork_hold_to_speed_up_title)
    val boostSpeedTitle = stringResource(R.string.player_artwork_hold_to_speed_up_rate_title)
    val matchesSpeedBoost = holdToSpeedUpTitle.contains(search.inputValue, ignoreCase = true) ||
        boostSpeedTitle.contains(search.inputValue, ignoreCase = true)
    AnimatedVisibility(
        visible = matchesVisibility || matchesArtwork || matchesVideoCrop || matchesSpeedBoost,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("appearance.card.cover"),
            title = stringResource(R.string.settings_player_artwork_section_title),
            icon = R.drawable.album,
            content = {
                ArtworkVisibilityEntries(
                    search = search,
                    matchesVisibility = matchesVisibility,
                    matchesVideoCrop = matchesVideoCrop,
                    showthumbnailState = showthumbnailState,
                    cropVideoThumbnailsState = cropVideoThumbnailsState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                    playerTypeState = playerTypeState,
                    swipeAnimationNoThumbnailState = swipeAnimationNoThumbnailState,
                )
                ArtworkSizeEntry(
                    search = search,
                    showthumbnailState = showthumbnailState,
                    thumbnailSizeDpState = thumbnailSizeDpState,
                    thumbnailSizeLDpState = thumbnailSizeLDpState,
                    thumbnailRoundnessDpState = thumbnailRoundnessDpState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                )
                ArtworkCarouselEntries(
                    search = search,
                    canExpandPlayer = canExpandPlayer,
                    showthumbnailState = showthumbnailState,
                    carouselState = carouselState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                    playerTypeState = playerTypeState,
                    carouselSizeState = carouselSizeState,
                )
                ArtworkPlayerStyleEntries(
                    search = search,
                    showthumbnailState = showthumbnailState,
                    thumbnailpauseState = thumbnailpauseState,
                    fadingedgeState = fadingedgeState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                    playerTypeState = playerTypeState,
                )
                ArtworkAnimationEntries(
                    search = search,
                    showthumbnailState = showthumbnailState,
                    showCoverThumbnailAnimationState = showCoverThumbnailAnimationState,
                    playerBackgroundColorsState = playerBackgroundColorsState,
                    coverThumbnailAnimationState = coverThumbnailAnimationState,
                )
                HiddenArtworkBlurEntry(search, showthumbnailState, noblurState)
                ArtworkSpeedBoostEntries(
                    matchesSpeedBoost = matchesSpeedBoost,
                    holdToSpeedUpTitle = holdToSpeedUpTitle,
                    boostSpeedTitle = boostSpeedTitle,
                    holdToSpeedUpState = holdToSpeedUpState,
                    holdToSpeedUpRateState = holdToSpeedUpRateState,
                )
            }
        )
    }
}

@Composable
private fun hiddenArtworkTransitionLabel(value: SwipeAnimationNoThumbnail): String = when (value) {
    SwipeAnimationNoThumbnail.Sliding -> stringResource(R.string.settings_transition_slide_vertical)
    SwipeAnimationNoThumbnail.Fade -> stringResource(R.string.settings_transition_fade)
    SwipeAnimationNoThumbnail.Scale -> stringResource(R.string.settings_transition_scale)
    SwipeAnimationNoThumbnail.Carousel -> stringResource(R.string.settings_player_artwork_carousel_label)
    SwipeAnimationNoThumbnail.Circle -> stringResource(R.string.player_artwork_transition_circular)
}

@UnstableApi
@Composable
private fun ArtworkVisibilityEntries(
    search: Search,
    matchesVisibility: Boolean,
    matchesVideoCrop: Boolean,
    showthumbnailState: MutableState<Boolean>,
    cropVideoThumbnailsState: MutableState<Boolean>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
    playerTypeState: MutableState<PlayerType>,
    swipeAnimationNoThumbnailState: MutableState<SwipeAnimationNoThumbnail>,
) {
    var showthumbnail by showthumbnailState
    var cropVideoThumbnails by cropVideoThumbnailsState
    val playerBackgroundColors by playerBackgroundColorsState
    val playerType by playerTypeState
    var swipeAnimationNoThumbnail by swipeAnimationNoThumbnailState

    if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_artwork_layout, "appearance.cover_and_thumbnail.section.layout", showDivider = false)
    if (matchesVisibility) {
        MediaVisibilityToggle(Modifier.settingsSearchTarget("appearance.cover_and_thumbnail.hide_media"))
    }
    SettingsEntryVisibility(visible = playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) {
        if (search.matchesSetting(R.string.settings_player_artwork_visible_label)) {
            OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("appearance.cover_and_thumbnail.show_thumbnail"),
            icon = R.drawable.image,
                title = stringResource(R.string.settings_player_artwork_visible_label),
                text = stringResource(R.string.player_artwork_show_thumbnail_description),
                isChecked = showthumbnail,
                onCheckedChange = {showthumbnail = it},
            )
        }
    }
    SettingsEntryVisibility(visible = !showthumbnail && playerType == PlayerType.Modern && !isLandscape) {

        if (search.matchesSetting(R.string.player_artwork_hidden_swipe_animation)) {
            OtherEnumValueSelectorSettingsEntry(
            text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_artwork_hidden_swipe_animation_description), hiddenArtworkTransitionLabel(swipeAnimationNoThumbnail)),
            icon = R.drawable.gesture,
                title = stringResource(R.string.player_artwork_hidden_swipe_animation),
                selectedValue = swipeAnimationNoThumbnail,
                onValueSelected = { swipeAnimationNoThumbnail = it },
                valueText = {
                    hiddenArtworkTransitionLabel(it)
                },
                modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 25.dp else 0.dp).settingsSearchTarget("appearance.cover_and_thumbnail.swipe_Animation_No_Thumbnail")
            )
        }
    }

    // This preference also controls lists, widgets and external media artwork.
    if (matchesVideoCrop) {
        OtherSwitchSettingEntry(
            icon = R.drawable.images_sharp,
            title = stringResource(R.string.settings_player_crop_video_artwork_label),
            text = stringResource(R.string.player_artwork_crop_video_thumbnails_description),
            isChecked = cropVideoThumbnails,
            onCheckedChange = { cropVideoThumbnails = it },
            modifier = Modifier.settingsSearchTarget("appearance.cover_and_thumbnail.crop_video_thumbnails")
        )
    }
}

@UnstableApi
@Composable
private fun ArtworkSizeEntry(
    search: Search,
    showthumbnailState: MutableState<Boolean>,
    thumbnailSizeDpState: MutableState<Float>,
    thumbnailSizeLDpState: MutableState<Float>,
    thumbnailRoundnessDpState: MutableState<Float>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
) {
    val showthumbnail by showthumbnailState
    var thumbnailSizeDp by thumbnailSizeDpState
    var thumbnailSizeLDp by thumbnailSizeLDpState
    val thumbnailRoundnessDp by thumbnailRoundnessDpState
    val playerBackgroundColors by playerBackgroundColorsState

    SettingsEntryVisibility(visible = showthumbnail) {
        Column {

            val landscape = isLandscape
            key(landscape) {
                val size = if (landscape) thumbnailSizeLDp else thumbnailSizeDp
                if (search.matchesSetting(R.string.player_thumbnail_size)) {
                    Column(modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 25.dp else 0.dp)) {
                        SliderSettingsEntry(
                            modifier = Modifier.settingsSearchTarget("appearance.cover_and_thumbnail.player_thumbnail_size"),
                            icon = R.drawable.resize,
                            title = stringResource(R.string.player_thumbnail_size),
                            text = stringResource(R.string.player_artwork_size_description),
                            state = size,
                            range = 0f..100f,
                            stepSize = 0f,
                            defaultValue = if (landscape) thumbnailSizeDp else DEFAULT_THUMBNAIL_SIZE_DP,
                            drawValuePoints = true,
                            isIntegerOnly = true,
                            onSlide = {
                                if (landscape) thumbnailSizeLDp = round(it)
                                else thumbnailSizeDp = round(it)
                            },
                            toDisplay = { it.toInt().toString() },
                            trailingContent = { ArtworkSizePreview(thumbnailRoundnessDp, size) },
                        )
                    }
                }
            }

        }
    }
}

@UnstableApi
@Composable
private fun ArtworkCarouselEntries(
    search: Search,
    canExpandPlayer: Boolean,
    showthumbnailState: MutableState<Boolean>,
    carouselState: MutableState<Boolean>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
    playerTypeState: MutableState<PlayerType>,
    carouselSizeState: MutableState<CarouselSize>,
) {
    val showthumbnail by showthumbnailState
    var carousel by carouselState
    val playerBackgroundColors by playerBackgroundColorsState
    val playerType by playerTypeState
    var carouselSize by carouselSizeState

    if (search.inputValue.isBlank()) SearchableSettingsSectionHeading(R.string.settings_group_artwork_motion, "appearance.cover_and_thumbnail.section.motion")

    if (showthumbnail && playerType == PlayerType.Modern && !isLandscape && canExpandPlayer) {
        if (search.matchesSetting(R.string.settings_player_artwork_carousel_label)) {
            OtherSwitchSettingEntry(
    icon = R.drawable.images_sharp,
                title = stringResource(R.string.settings_player_artwork_carousel_label),
                text = stringResource(R.string.player_artwork_carousel_description),
                isChecked = carousel,
                onCheckedChange = { carousel = it },
                modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 25.dp else 0.dp).settingsSearchTarget("appearance.cover_and_thumbnail.carousel")
            )
        }

        if (search.matchesSetting(R.string.settings_player_expanded_artwork_size_label)) {
            OtherEnumValueSelectorSettingsEntry(
    text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_artwork_carousel_size_description), carouselSize.text),
    icon = R.drawable.resize,
                title = stringResource(R.string.settings_player_expanded_artwork_size_label),
                selectedValue = carouselSize,
                onValueSelected = { carouselSize = it },
                valueText = { it.text },
                modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 25.dp else 0.dp).settingsSearchTarget("appearance.cover_and_thumbnail.carouselsize")
            )
        }
    }
}

@UnstableApi
@Composable
private fun ArtworkPlayerStyleEntries(
    search: Search,
    showthumbnailState: MutableState<Boolean>,
    thumbnailpauseState: MutableState<Boolean>,
    fadingedgeState: MutableState<Boolean>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
    playerTypeState: MutableState<PlayerType>,
) {
    val showthumbnail by showthumbnailState
    var thumbnailpause by thumbnailpauseState
    var fadingedge by fadingedgeState
    val playerBackgroundColors by playerBackgroundColorsState
    val playerType by playerTypeState

    if (showthumbnail && playerType == PlayerType.Modern) {
        if (search.matchesSetting(R.string.settings_player_artwork_fading_edge_label)) {
            OtherSwitchSettingEntry(
    icon = R.drawable.drop_blur,
                title = stringResource(R.string.settings_player_artwork_fading_edge_label),
                text = stringResource(R.string.player_artwork_edge_fade_description),
                isChecked = fadingedge,
                onCheckedChange = { fadingedge = it },
                modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 25.dp else 0.dp).settingsSearchTarget("appearance.cover_and_thumbnail.fadingedge")
            )
        }
    }

    if (showthumbnail && playerType == PlayerType.Essential) {

        if (search.matchesSetting(R.string.settings_player_artwork_shrink_when_paused_label)) {
            OtherSwitchSettingEntry(
    icon = R.drawable.pause,
                title = stringResource(R.string.settings_player_artwork_shrink_when_paused_label),
                text = stringResource(R.string.player_artwork_shrink_when_paused_description),
                isChecked = thumbnailpause,
                onCheckedChange = { thumbnailpause = it },
                modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 25.dp else 0.dp).settingsSearchTarget("appearance.cover_and_thumbnail.thumbnailpause")
            )
        }

    }
}

@UnstableApi
@Composable
private fun ArtworkAnimationEntries(
    search: Search,
    showthumbnailState: MutableState<Boolean>,
    showCoverThumbnailAnimationState: MutableState<Boolean>,
    playerBackgroundColorsState: MutableState<PlayerBackgroundColors>,
    coverThumbnailAnimationState: MutableState<ThumbnailCoverType>,
) {
    val showthumbnail by showthumbnailState
    var showCoverThumbnailAnimation by showCoverThumbnailAnimationState
    val playerBackgroundColors by playerBackgroundColorsState
    var coverThumbnailAnimation by coverThumbnailAnimationState

    if (showthumbnail && search.matchesSetting(R.string.settings_player_artwork_animation_enabled_label)) {
        OtherSwitchSettingEntry(
            icon = R.drawable.images_sharp,
            title = stringResource(R.string.settings_player_artwork_animation_enabled_label),
            text = stringResource(R.string.player_artwork_animation_enabled_description),
            isChecked = showCoverThumbnailAnimation,
            onCheckedChange = { showCoverThumbnailAnimation = it },
            modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 25.dp else 0.dp).settingsSearchTarget("appearance.cover_and_thumbnail.show_cover_thumbnail_animation")
        )
        SettingsEntryVisibility(visible = showCoverThumbnailAnimation) {
            Column {
                if (search.matchesSetting(R.string.settings_player_artwork_animation_style_label)) {
                    OtherEnumValueSelectorSettingsEntry(
        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.player_artwork_animation_style_description), coverThumbnailAnimation.text),
        icon = R.drawable.images_sharp,
                        title = stringResource(R.string.settings_player_artwork_animation_style_label),
                        selectedValue = coverThumbnailAnimation,
                        onValueSelected = { coverThumbnailAnimation = it },
                        valueText = { it.text },
                        modifier = Modifier.padding(start = if (playerBackgroundColors == PlayerBackgroundColors.BlurredCoverColor) 50.dp else 25.dp).settingsSearchTarget("appearance.cover_and_thumbnail.cover_thumbnail_animation_type")
                    )
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun HiddenArtworkBlurEntry(
    search: Search,
    showthumbnailState: MutableState<Boolean>,
    noblurState: MutableState<Boolean>,
) {
    val showthumbnail by showthumbnailState
    var noblur by noblurState

    SettingsEntryVisibility(visible = !showthumbnail) {
        if (search.matchesSetting(R.string.settings_player_background_blur_disabled_without_lyrics_label)) {
            OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("appearance.cover_and_thumbnail.noblur"),
            icon = R.drawable.eye_off,
                title = stringResource(R.string.settings_player_background_blur_disabled_without_lyrics_label),
                text = stringResource(R.string.player_artwork_blur_disabled_description),
                isChecked = noblur,
                onCheckedChange = { noblur = it }
            )
        }

    }
}

@UnstableApi
@Composable
private fun ArtworkSpeedBoostEntries(
    matchesSpeedBoost: Boolean,
    holdToSpeedUpTitle: String,
    boostSpeedTitle: String,
    holdToSpeedUpState: MutableState<Boolean>,
    holdToSpeedUpRateState: MutableState<Float>,
) {
    var holdToSpeedUp by holdToSpeedUpState
    var holdToSpeedUpRate by holdToSpeedUpRateState

    if (matchesSpeedBoost) {
        OtherSwitchSettingEntry(
            modifier = Modifier.settingsSearchTarget("appearance.cover_and_thumbnail.hold_to_speed_up"),
            icon = R.drawable.play_forward,
            title = holdToSpeedUpTitle,
            text = stringResource(R.string.player_artwork_hold_to_speed_up_description),
            isChecked = holdToSpeedUp,
            onCheckedChange = { holdToSpeedUp = it }
        )
        SettingsEntryVisibility(visible = holdToSpeedUp) {
            SliderSettingsEntry(
                modifier = Modifier
                    .padding(start = 25.dp)
                    .settingsSearchTarget("appearance.cover_and_thumbnail.hold_to_speed_up_rate"),
                icon = R.drawable.slow_motion,
                title = boostSpeedTitle,
                text = stringResource(R.string.player_artwork_hold_to_speed_up_rate_description),
                state = holdToSpeedUpRate.takeIf { it in HOLD_TO_SPEED_UP_RATE_RANGE }
                    ?: DEFAULT_HOLD_TO_SPEED_UP_RATE,
                range = HOLD_TO_SPEED_UP_RATE_RANGE,
                defaultValue = DEFAULT_HOLD_TO_SPEED_UP_RATE,
                stepSize = 0.1f,
                onSlide = { holdToSpeedUpRate = round(it * 10f) / 10f },
                toDisplay = { stringResource(R.string.player_playback_speed_value, it) },
                snapToSteps = true,
            )
        }
    }
}

@Composable
private fun ArtworkSizePreview(roundness: Float, size: Float) {
    val shape = if (roundness >= 48f) CircleShape else RoundedCornerShape(BoundedCornerSize(roundness.dp, 0.25f))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(36.dp).border(width = 1.dp, color = colorPalette().accent, shape = shape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.padding(((100f - size) * 0.15f).dp)
                    .fillMaxSize().background(color = colorPalette().accent.copy(alpha = 0.5f), shape = shape),
            )
        }
    }
}
