package app.n_zik.android.feature.settings.dialog.shared

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabPosition
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.dialog.common.presence.dialogInputEnabled
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.design.styling.colorPalette

/** Fade through one body so its lazy list and drag state are never attached to two pages at once. */
@Stable
internal class SettingsDialogTabTransition(initialIndex: Int) {
    private val opacity = Animatable(1f)
    private var resetOnReopen = false
    val alpha: Float get() = opacity.value

    var selectedIndex by mutableIntStateOf(initialIndex)
        private set
    var displayedIndex by mutableIntStateOf(initialIndex)
        private set

    fun select(index: Int) {
        selectedIndex = index
    }

    suspend fun show(index: Int, motionAllowed: Boolean, dialogActive: Boolean, openingIndex: Int) {
        if (!dialogActive) {
            resetOnReopen = true
            return
        }
        if (resetOnReopen) {
            resetOnReopen = false
            displayedIndex = openingIndex
            selectedIndex = openingIndex
            opacity.snapTo(1f)
            return
        }
        if (!motionAllowed) {
            displayedIndex = index
            opacity.snapTo(1f)
            return
        }
        if (displayedIndex != index) {
            opacity.animateTo(0f, tween(80))
            displayedIndex = index
        }
        if (opacity.value < 1f) opacity.animateTo(1f, tween(100))
    }
}

@Composable
internal fun rememberSettingsDialogTabTransition(
    tabCount: Int,
    scopeKey: Any? = null,
): SettingsDialogTabTransition {
    val nestedTab = LocalSettingsTargets.current?.nestedTarget?.nestedDestination?.tabIndex
    val openingIndex = nestedTab?.takeIf { it in 0 until tabCount } ?: 0
    val transition = remember(scopeKey) { SettingsDialogTabTransition(openingIndex) }
    val selectedIndex = transition.selectedIndex
    val motionAllowed = isGlassMotionAllowed()
    val dialogActive = dialogInputEnabled
    LaunchedEffect(transition, selectedIndex, motionAllowed, dialogActive) {
        transition.show(selectedIndex, motionAllowed, dialogActive, openingIndex)
    }
    return transition
}

/** Centers fitting category tabs while retaining Material scrolling for wider labels. */
@Composable
internal fun SettingsDialogTabRow(
    labels: List<String>,
    selectedTabIndex: Int,
    containerTestTag: String = "settingsDialogTabContainer",
    equalWidthWhenFitting: Boolean = false,
    followNestedTarget: Boolean = true,
    fittingLabelPadding: Dp = 16.dp,
    onTabSelected: (Int) -> Unit,
) {
    val target = LocalSettingsTargets.current?.nestedTarget.takeIf { followNestedTarget }
    LaunchedEffect(target?.id) {
        target?.nestedDestination?.tabIndex?.takeIf { it in labels.indices }?.let { index ->
            if (selectedTabIndex != index) onTabSelected(index)
        }
    }
    val textStyle = MaterialTheme.typography.titleSmall.copy(textAlign = TextAlign.Center)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val naturalWidths = labels.map { label ->
        val textWidth = textMeasurer.measure(label, style = textStyle, softWrap = false).size.width
        with(density) {
            (textWidth + 2 * fittingLabelPadding.roundToPx()).toDp()
        }
    }
    val tabWidths = naturalWidths.map { it.coerceAtLeast(TabRowDefaults.ScrollableTabRowMinTabWidth) }
    val edgeWidth = with(density) { (2 * 8.dp.roundToPx()).toDp() }
    val contentWidth = tabWidths.fold(edgeWidth) { total, width -> total + width }
    val indicator: @Composable (List<TabPosition>) -> Unit = { tabPositions ->
        tabPositions.getOrNull(selectedTabIndex)?.let { position ->
            TabRowDefaults.SecondaryIndicator(
                modifier = Modifier.tabIndicatorOffset(position).testTag("settingsDialogTabIndicator"),
                color = colorPalette().accent,
            )
        }
    }
    val tabs: @Composable (Boolean) -> Unit = { equalWidth ->
        labels.forEachIndexed { index, label ->
            val width = if (equalWidth) Modifier else Modifier.width(tabWidths[index])
            if (equalWidth && fittingLabelPadding != 16.dp) {
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { onTabSelected(index) },
                    modifier = width.testTag("settingsDialogTab$index"),
                    selectedContentColor = colorPalette().accent,
                    unselectedContentColor = colorPalette().textSecondary,
                ) {
                    Box(Modifier.heightIn(min = 48.dp).padding(horizontal = fittingLabelPadding), contentAlignment = Alignment.Center) {
                        Text(label, style = textStyle, softWrap = false, maxLines = 1)
                    }
                }
            } else Tab(
                selected = selectedTabIndex == index,
                onClick = { onTabSelected(index) },
                modifier = width.testTag("settingsDialogTab$index"),
                text = { Text(label, style = textStyle, softWrap = false) },
                selectedContentColor = colorPalette().accent,
                unselectedContentColor = colorPalette().textSecondary,
            )
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().testTag(containerTestTag),
        contentAlignment = Alignment.Center,
    ) {
        val equalWidth = equalWidthWhenFitting && naturalWidths.all { it * labels.size <= maxWidth }
        if (equalWidth) {
            TabRow(
                selectedTabIndex = selectedTabIndex,
                modifier = Modifier.fillMaxWidth().testTag("settingsDialogTabRow"),
                containerColor = Color.Transparent,
                divider = {},
                indicator = indicator,
            ) { tabs(true) }
        } else {
            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                modifier = Modifier.width(contentWidth.coerceAtMost(maxWidth)).testTag("settingsDialogTabRow"),
                containerColor = Color.Transparent,
                divider = {},
                edgePadding = 8.dp,
                indicator = indicator,
            ) { tabs(false) }
        }
    }
}
