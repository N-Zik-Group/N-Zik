package app.n_zik.android.feature.search.components.bar

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import androidx.compose.ui.zIndex
import app.n_zik.android.R
import app.n_zik.android.design.glass.controls.LiquidButton
import app.n_zik.android.design.glass.controls.glassSearchBarBackground
import app.n_zik.android.design.glass.controls.inputSelectionColors
import app.n_zik.android.design.glass.material.surfaces.GlassMaterialContainerScope
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.capture.rememberInlineGlassBackdrop
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.icons.LeadingIconBadge
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold

/** One round action bubble rendered at the trailing edge of the shrunken bar. */
data class SearchBarBubble(
    val iconRes: Int,
    val contentDescriptionRes: Int,
    val active: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Pill search with optional action bubbles and consuming Back dismissal.
 * [backSessionActive] lets expandable hosts include visible or pending-focus sessions;
 * direct permanent bars default to actual focus. [onBackDismiss] preserves the query.
 */
@Composable
fun UnifiedSearchBar(
    input: TextFieldValue,
    onInputChanged: (TextFieldValue) -> Unit,
    placeholderRes: Int,
    modifier: Modifier = Modifier,
    baseSurface: Color? = null,
    actionBubbles: List<SearchBarBubble> = emptyList(),
    onClear: () -> Unit,
    onSearch: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
    onFocused: (Boolean) -> Unit = {},
    textFieldTestTag: String? = null,
    backSessionActive: Boolean? = null,
    canConsumeBack: (() -> Boolean)? = null,
    onBackDismiss: () -> Unit = {},
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val glassSettings = rememberGlassSettings()
    val barShape = uiRoundnessShape()

    key(isFocused) {
        SearchBackHandler(active = backSessionActive ?: isFocused, canConsumeBack = canConsumeBack) {
            onBackDismiss()
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
    }

    // +1 = the clear (X) bubble; 48dp bubble + 8dp spacing, 12dp bar-to-bubble gap
    val bubbleCount = actionBubbles.size + 1
    val bubbleAreaTarget = 12.dp + bubbleCount * 48.dp + (bubbleCount - 1) * 8.dp
    // Resize before bubble entry, and after bubble exit, so the fixed-size circles
    // never appear squashed against the moving bar edge.
    val bubbleAreaWidth by animateDpAsState(
        targetValue = if (isFocused) bubbleAreaTarget else 0.dp,
        animationSpec = if (isFocused) tween(200) else tween(200, delayMillis = 250),
        label = "unifiedSearchBarBubbleArea"
    )
    // Bubbles travel from below and beyond the trailing edge.
    val bubbleEntryY = 64.dp
    val bubbleSlide by animateDpAsState(
        targetValue = if (isFocused) 0.dp else bubbleAreaTarget,
        animationSpec = if (isFocused) tween(250, delayMillis = 200) else tween(250),
        label = "unifiedSearchBarBubbleSlide"
    )
    val bubbleDrop by animateDpAsState(
        targetValue = if (isFocused) 0.dp else bubbleEntryY,
        animationSpec = if (isFocused) tween(250, delayMillis = 200) else tween(250),
        label = "unifiedSearchBarBubbleDrop"
    )
    val bubbleAlpha by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0f,
        // Entry: fade in at the trip start (a late fade hides the ascent).
        // Exit: fade out over the last stretch, at the starting spot.
        animationSpec = if (isFocused) tween(100, delayMillis = 200) else tween(100, delayMillis = 150),
        label = "unifiedSearchBarBubbleAlpha"
    )

    Row(
        modifier = modifier.fillMaxWidth().zIndex(1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val barFill = surfaceColor(baseSurface ?: colorPalette().background1)
        val pageFill = colorPalette().background0
        val glassBar = glassSettings.usesGlassMaterial(GlassArea.SearchBars)
        val sourceBackdrop = rememberInlineGlassBackdrop(pageFill)
        val foregroundFill = if (glassBar) glassFilmColor(
            glassSettings.forArea(GlassArea.SearchBars), barFill, menu = false,
        ) else barFill
        val barSurface = effectiveSurfaceColor(pageFill, foregroundFill)
        val barDarkness = if (glassBar) glassSurfaceDarkness(glassSettings) else 0f
        GlassMaterialContainerScope(
            modifier = Modifier.weight(1f),
            materialSource = sourceBackdrop.takeIf { glassBar },
            foregroundFill = foregroundFill.takeIf { glassBar },
            sectionFilm = if (glassBar) null else barFill.compositeOver(pageFill),
            material = if (glassBar) { exported ->
                Modifier.glassSearchBarBackground(
                    backgroundColor = pageFill,
                    containerColor = barFill,
                    shape = barShape,
                    shadowColor = colorPalette().accent.copy(alpha = 0.3f),
                    shadowElevation = 8.dp,
                    settings = glassSettings,
                    exportedBackdrop = exported,
                    sourceBackdrop = sourceBackdrop,
                )
            } else null,
        ) { material ->
            Box(
                modifier = material.then(if (glassBar) Modifier else Modifier.glassSearchBarBackground(
                        backgroundColor = pageFill,
                        containerColor = barFill,
                        shape = barShape,
                        shadowColor = colorPalette().accent.copy(alpha = 0.3f),
                        shadowElevation = 8.dp,
                        settings = glassSettings,
                    ))
                    .clip(barShape)
                    // Padding taps must focus search instead of reaching the underlying list.
                    .clickable { focusRequester.requestFocus() }
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .testTag("unified_search_bar"),
            ) {
                SearchBarForegroundContent(barSurface.takeIf { glassBar }) {
                    CompositionLocalProvider(
                        LocalGlassMaterialSource provides LocalGlassContainerBackdrop.current,
                        LocalTextSelectionColors provides colorPalette().inputSelectionColors(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LeadingIconBadge(
                                iconRes = R.drawable.search,
                                contentDescription = stringResource(R.string.search_title),
                                modifier = Modifier.size(width = 32.dp, height = 20.dp),
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            BasicTextField(
                                value = input,
                                onValueChange = { newValue ->
                                    onInputChanged(
                                        newValue.copy(
                                            text = newValue.text,
                                            selection = newValue.selection
                                        )
                                    )
                                },
                                textStyle = typography().xs.semiBold.let {
                                    if (glassBar) it.copy(color = glassPaneForeground(it.color, barSurface, TextContrast, barDarkness)) else it
                                },
                                singleLine = true,
                                maxLines = 1,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    onSearch()
                                    keyboardController?.hide()
                                    focusManager.clearFocus(force = true)
                                }),
                                cursorBrush = SolidColor(if (glassBar) glassPaneForeground(colorPalette().text, barSurface,
                                    IconContrast, barDarkness, glyph = true) else colorPalette().text),
                                decorationBox = { innerTextField ->
                                    if (input.text.isEmpty()) {
                                        BasicText(
                                            text = stringResource(placeholderRes),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = typography().xs.semiBold.secondary.let {
                                                if (glassBar) it.copy(color = glassPaneForeground(it.color, barSurface, TextContrast, barDarkness)) else it
                                            },
                                        )
                                    }

                                    innerTextField()
                                },
                                modifier = (
                                    if (textFieldTestTag != null) Modifier.weight(1f).testTag(textFieldTestTag)
                                    else Modifier.weight(1f)
                                    ).onFocusChanged { focused ->
                                        isFocused = focused.isFocused
                                        onFocused(focused.isFocused)
                                    }
                                    .focusRequester(focusRequester),
                            )
                        }
                    }
                }
            }
        }

        // Animate the bubble area's width while keeping each travelling bubble fixed-size.
        Box(
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .width(bubbleAreaWidth),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .offset { IntOffset(bubbleSlide.roundToPx(), bubbleDrop.roundToPx()) }
                    .graphicsLayer { alpha = bubbleAlpha }
                    .padding(start = 12.dp),
            ) {
                actionBubbles.forEach { bubble ->
                    SearchBarBubbleButton(bubble, glassSettings)
                }

                // X clears the query and closes the search: hides the keyboard and
                // drops focus so the bar returns to its full-width resting state.
                SearchBarBubbleButton(
                    SearchBarBubble(
                        iconRes = R.drawable.close,
                        contentDescriptionRes = R.string.common_action_clear,
                        onClick = {
                            onClear()
                            keyboardController?.hide()
                            focusManager.clearFocus(force = true)
                        },
                    ),
                    glassSettings,
                )
            }
        }
    }
}

@Composable
internal fun SearchBarBubbleButton(bubble: SearchBarBubble, glassSettings: GlassSettings) {
    val actionShape = uiRoundnessShape()
    val bubbleFill = surfaceColor(colorPalette().background2)
    val glassBubble = glassSettings.usesGlassMaterial(GlassArea.SearchBars)
    val bubbleSurface = effectiveSurfaceColor(surfaceBackdropColor(), if (glassBubble)
        glassFilmColor(glassSettings.forArea(GlassArea.SearchBars), bubbleFill, menu = false) else bubbleFill)
    val nativeInk = if (bubble.active) colorPalette().text else colorPalette().favoritesIcon
    val bubbleInk = if (glassBubble) glassPaneForeground(nativeInk, bubbleSurface, IconContrast,
        glassSurfaceDarkness(glassSettings), glyph = true) else nativeInk
    if (glassBubble) {
        val backdrop = rememberInlineGlassBackdrop(colorPalette().background0)
        LiquidButton(
            onClick = bubble.onClick,
            backdrop = backdrop,
            modifier = Modifier.size(48.dp).testTag("unified_search_bubble_${bubble.iconRes}"),
            settings = glassSettings.forArea(GlassArea.SearchBars),
            filmColor = bubbleFill,
            contentHeight = 48.dp,
            contentPadding = 0.dp,
            shape = actionShape,
        ) {
            Icon(
                painter = painterResource(bubble.iconRes),
                contentDescription = stringResource(bubble.contentDescriptionRes),
                tint = bubbleInk,
                modifier = Modifier.size(20.dp),
            )
        }
        return
    }
    // clip before clickable so the ripple indication follows the shape instead
    // of staying a square; background2 surface keeps the pitch-black fallback.
    val shape = actionShape
    Box(
        modifier = Modifier
            .size(48.dp)
            .glassSearchBarBackground(
                backgroundColor = colorPalette().background0,
                containerColor = bubbleFill,
                shape = shape,
                shadowColor = Color.Transparent,
                settings = glassSettings,
            )
            .clip(shape)
            .clickable(onClick = bubble.onClick)
            .testTag("unified_search_bubble_${bubble.iconRes}"),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(bubble.iconRes),
            contentDescription = stringResource(bubble.contentDescriptionRes),
            tint = bubbleInk,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SearchBarForegroundContent(surface: Color?, content: @Composable () -> Unit) {
    if (surface == null) content() else SurfaceForegroundContent(surface, content = content)
}
