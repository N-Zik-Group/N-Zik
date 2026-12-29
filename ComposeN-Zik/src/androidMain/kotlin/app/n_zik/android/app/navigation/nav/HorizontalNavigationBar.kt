package app.n_zik.android.app.navigation.nav

import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController

import app.n_zik.android.app.navigation.dock.ClassicBottomDockNavigation
import app.n_zik.android.app.navigation.dock.DockToolbarPreferences
import app.n_zik.android.app.navigation.dock.FloatingDockDimensions
import app.n_zik.android.app.navigation.dock.FloatingDockEnvironment
import app.n_zik.android.app.navigation.dock.FloatingDockNavigation
import app.n_zik.android.app.navigation.dock.LocalFloatingDock
import app.n_zik.android.app.navigation.header.LocalUnifiedTopGlassSurface
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.options.NavigationBarType
import app.n_zik.android.app.navigation.tabs.layout.NavigationButtonSlots
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.buttons.Button
import app.n_zik.android.design.buttons.icon.TextIconButton
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.navigationSurfaceColor
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.trackBottomNavigationForToasts
import app.n_zik.android.feature.home.screen.header.LocalSharedHomeHeaderGlass
import app.n_zik.android.feature.player.components.miniplayer.TOP_NAV_BAR_HEIGHT

/** Animate selection independently while reading colors from the currently displayed theme. */
@Composable
internal fun navigationTabInk(selection: Transition<Int>, index: Int): Color {
    val selected by selection.animateFloat(label = "navigationTabSelection") { tab ->
        if (tab == index) 1f else 0f
    }
    val palette = colorPalette()
    return when (val progress = selected.coerceIn(0f, 1f)) {
        0f -> palette.textDisabled
        1f -> palette.text
        else -> lerp(palette.textDisabled, palette.text, progress)
    }
}

/** Native Top keeps the native type scale and icon size while mirroring Bottom vertically. */
@Composable
internal fun NativeTopNavigationTabContent(text: String, iconId: Int, color: Color) {
    val many = LocalIsManyButtons.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceAround,
        modifier = Modifier.padding(5.dp * if (many) .75f else 1f).fillMaxSize(),
    ) {
        BasicText(
            text,
            style = TextStyle(
                fontSize = if (many) typography().xxxs.semiBold.fontSize else typography().xs.semiBold.fontSize,
                fontWeight = typography().xs.semiBold.fontWeight,
                fontFamily = typography().xs.semiBold.fontFamily,
                color = color,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(5.dp))
        Box(Modifier.testTag("horizontalNavigationTabIcon")) {
            Button(iconId, color, 0.dp, 20.dp).Draw()
        }
    }
}

/** Fits the floating rail's inset slot without spending the label's height on icon spacing. */
@Composable
internal fun NativeFloatingNavigationTabContent(text: String, iconId: Int, color: Color) {
    val many = LocalIsManyButtons.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        modifier = Modifier.padding(6.dp * if (many) .75f else 1f).fillMaxSize(),
    ) {
        Box(Modifier.testTag("horizontalNavigationTabIcon")) {
            Button(iconId, color, 0.dp, 20.dp).Draw()
        }
        BasicText(
            text,
            style = TextStyle(
                fontSize = if (many) typography().xxxs.semiBold.fontSize else typography().xxs.semiBold.fontSize,
                lineHeight = if (many) 12.sp else 14.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                fontWeight = typography().xs.semiBold.fontWeight,
                fontFamily = typography().xs.semiBold.fontFamily,
                color = color,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// Shown when "Navigation bar position" is set to "top" or "bottom"
class HorizontalNavigationBar(
    override val tabIndex: Int,
    val onTabChanged: (Int) -> Unit,
    navController: NavController,
    modifier: Modifier = Modifier
): AbstractNavigationBar( navController, modifier ) {
    private val tabIcons = NavigationButtonSlots<Pair<Int, Pair<Int, String>>>()
    private val dockTabs = NavigationButtonSlots<Pair<Int, String>>()

    @Composable
    private fun navButtonProperties(): Modifier {
        val padding: Dp = 4.dp
        val size: Dp = 24.dp
        val border: Shape = uiRoundnessShape()

        return Modifier.padding( all = padding )
                       .size( size )
                       .clip( shape = border )
    }

    @Composable
    private fun bottomPadding(): Dp {
        return if ( NavigationBarPosition.BottomFloating.isCurrent() )
            Dimensions.navBarBottomPadding(true)
        else if ( NavigationBarPosition.Bottom.isCurrent() )
            Dimensions.navBarBottomPadding(false)
        else
            5.dp
    }

    private fun topPadding(): Dp = 0.dp

    @Composable
    override fun add(buttons: @Composable (@Composable (Int, String, Int) -> Unit) -> Unit) {
        val transition = updateTransition(targetState = tabIndex, label = null)
        val isFloating = NavigationBarPosition.BottomFloating.isCurrent()

        val resources = LocalContext.current.resources
        buttons { index, text, iconId ->
            tabIcons.register(index, index to (iconId to text))
            dockTabs.register(index, index to resources.getResourceEntryName(iconId))
            tabIndices.register(index, index)
            buttonList.register(index) {
                val color = navigationTabInk(transition, index)
                val button: Button =
                    if (NavigationBarType.IconOnly.isCurrent())
                        Button(iconId, color, 12.dp, if (isFloating) 24.dp else 20.dp)
                    else
                        TextIconButton(text, iconId, color, 0.dp, 20.dp, textSpacing = if (isFloating) 12.dp else 5.dp, isCompact = isFloating)

                val glass = rememberGlassSettings()
                if (glass.usesGlassMaterial(GlassArea.Nav)) {
                    GlassNavigationTab(text, iconId, index == tabIndex,
                        NavigationBarType.IconAndText.isCurrent(), color,
                        labelAbove = NavigationBarPosition.Top.isCurrent()) { onTabChanged(index) }
                } else Box(Modifier.semantics {
                    contentDescription = text; selected = index == tabIndex; role = Role.Tab
                }.clip(uiRoundnessShape()).clickable { onTabChanged(index) }, contentAlignment = Alignment.Center) {
                    if (NavigationBarPosition.Top.isCurrent() && NavigationBarType.IconAndText.isCurrent())
                        NativeTopNavigationTabContent(text, iconId, color)
                    else if (isFloating && NavigationBarType.IconAndText.isCurrent())
                        NativeFloatingNavigationTabContent(text, iconId, color)
                    else button.Draw()
                }
            }
        }
    }

    @Composable
    override fun BackButton(): NavigationButton {
        val button = super.BackButton()
        button.modifier = this.navButtonProperties()
        return button
    }

    @Composable
    override fun SettingsButton(): NavigationButton {
        val button = super.SettingsButton()
        button.modifier = this.navButtonProperties()
        return button
    }

    @Composable
    override fun StatsButton(): NavigationButton {
        val button = super.StatsButton()
        button.modifier = this.navButtonProperties()
        return button
    }

    @Composable
    override fun SearchButton(): NavigationButton {
        val button = super.SearchButton()
        button.modifier = this.navButtonProperties()
        return button
    }

    @Composable
    override fun Draw() {
        if( buttonList.size < 2 ) return
        val selectedTab = tabIcons.toList().firstOrNull { it.first == tabIndex }?.second
        val glassSettings = rememberGlassSettings()
        val useGlass = glassSettings.usesGlassMaterial(GlassArea.Nav)
        val unifiedTopSurface = (LocalSharedHomeHeaderGlass.current
            ?.takeIf { it.topNavigation && it.owner != null }?.surface
            ?: LocalUnifiedTopGlassSurface.current).takeIf { NavigationBarPosition.Top.isCurrent() }

        val isFloating = NavigationBarPosition.BottomFloating.isCurrent()
        val isIconOnly = NavigationBarType.IconOnly.isCurrent()
        val dock = LocalFloatingDock.current
        if (isFloating && dock?.enabled == true) {
            FloatingTabs(dock, glassSettings, selectedTab)
            return
        }

        val isTop = NavigationBarPosition.Top.isCurrent()
        if ((NavigationBarPosition.Bottom.isCurrent() || isTop) && dock?.enabled == true) {
            DockTabs(dock, glassSettings, useGlass, selectedTab, isTop)
            return
        }

        StandaloneTabs(isFloating, isIconOnly, useGlass, glassSettings, unifiedTopSurface)
    }

    @Composable
    private fun StandaloneTabs(
        isFloating: Boolean,
        isIconOnly: Boolean,
        useGlass: Boolean,
        glassSettings: GlassSettings,
        unifiedTopSurface: LayerBackdrop?,
    ) {
        val floatingHeight = if (isIconOnly) Dimensions.floatingNavBarIconOnlyHeight else Dimensions.floatingNavBarHeight
        val widthFraction = if (isIconOnly) {
            if (buttonList.size > 5) 0.95f else 0.85f
        } else {
            0.95f
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Bottom,
            // Glass keeps its full control height above Android's navigation buttons.
            modifier = modifier.padding(
                top = topPadding(),
                bottom = if (isFloating || (useGlass && NavigationBarPosition.Bottom.isCurrent())) bottomPadding() else 0.dp,
            )
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceAround,
                modifier = Modifier
                    .then(if (isFloating) Modifier.fillMaxWidth(widthFraction) else Modifier.fillMaxWidth())
                    .height(if (useGlass) GlassNavigationBarHeight else if (isFloating) floatingHeight else Dimensions.navigationBarHeight - 10.dp + bottomPadding())
            ) {
                StandaloneTabSurface(isFloating, useGlass, glassSettings, unifiedTopSurface)
            }
        }
    }

    @Composable
    private fun FloatingTabs(
        dock: FloatingDockEnvironment,
        glassSettings: GlassSettings,
        selectedTab: Pair<Int, String>?,
    ) {
        val dockOrder by rememberPreference(DockToolbarPreferences.orderKey, "")
        val metadata = dockTabs.toList().toMap()
        val orderedIds = DockToolbarPreferences.orderedIds(metadata.values.toList(), dockOrder)
        val orderedIndices = tabIndices.toList().sortedBy { index ->
            orderedIds.indexOf(metadata[index]).let { if (it < 0) Int.MAX_VALUE else it }
        }
        val openSearch = { navController.navigate(NavRoutes.search.name) }
        FloatingDockNavigation(
            dock = dock,
            expandedHeight = FloatingDockDimensions.expandedHeight.dp,
            bottomPadding = bottomPadding(),
            onSearch = openSearch,
            showSearch = false,
            selectedTab = selectedTab,
            tabsCount = orderedIndices.size,
            selectedIndex = orderedIndices.indexOf(tabIndex).coerceAtLeast(0),
        ) { tabsModifier, surfaceBackdrop ->
            GlassNavigationTabs(
                selectedIndex = tabIndex, indices = orderedIndices,
                onTabChanged = onTabChanged,
                settings = glassSettings.forArea(GlassArea.Nav), vertical = false, modifier = tabsModifier,
                drawContainer = false, externalSurfaceBackdrop = surfaceBackdrop,
            ) {
                CompositionLocalProvider(LocalIsManyButtons provides (buttonList.size > 5)) {
                    DrawButtons(orderedIndices)
                }
            }
        }
    }

    @Composable
    private fun DockTabs(
        dock: FloatingDockEnvironment,
        glassSettings: GlassSettings,
        useGlass: Boolean,
        selectedTab: Pair<Int, String>?,
        isTop: Boolean,
    ) {
        val indices = tabIndices.toList()
        ClassicBottomDockNavigation(
            dock = dock,
            rowHeight = if (useGlass) GlassNavigationBarHeight else if (isTop) TOP_NAV_BAR_HEIGHT
                else Dimensions.navigationBarHeight - 10.dp,
            bottomPadding = if (isTop) 0.dp else bottomPadding(),
            selectedTab = selectedTab,
            tabsCount = indices.size,
            selectedIndex = indices.indexOf(tabIndex).coerceAtLeast(0),
            modifier = modifier,
            top = isTop,
        ) { tabsModifier, backdrop ->
            Row(tabsModifier, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxSize()) {
                    if (useGlass) GlassNavigationTabs(
                        selectedIndex = tabIndex, indices = indices, onTabChanged = onTabChanged,
                        settings = glassSettings.forArea(GlassArea.Nav), vertical = false,
                        modifier = Modifier.fillMaxSize(), drawContainer = false,
                        externalSurfaceBackdrop = backdrop,
                    ) {
                        CompositionLocalProvider(LocalIsManyButtons provides (buttonList.size > 5)) {
                            DrawButtons()
                        }
                    } else Row(
                        Modifier.fillMaxSize().padding(horizontal = 16.dp)
                            .padding(bottom = if (isTop) 5.dp else 0.dp)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        CompositionLocalProvider(LocalIsManyButtons provides (buttonList.size > 5)) {
                            DrawButtons()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Modifier.standaloneTabBackground(
        useGlass: Boolean,
        shape: Shape,
        nativeColor: Color,
        settings: GlassSettings,
    ): Modifier {
        val top = NavigationBarPosition.Top.isCurrent()
        if (useGlass) return this
        val base = if (top) background(colorPalette().background0) else this
        return base.clip(shape).background(nativeColor).glassAreaContour(settings, GlassArea.Nav, shape)
    }

    @Composable
    private fun StandaloneTabSurface(
        isFloating: Boolean,
        useGlass: Boolean,
        glassSettings: GlassSettings,
        unifiedTopSurface: LayerBackdrop?,
    ) {
        val scrollState = rememberScrollState()
        // Top navigation uses the same user-selected roundness as the dock.
        val roundedCornerShape = when {
            NavigationBarPosition.Top.isCurrent() -> topNavigationBarShape(uiRoundnessShape())
            isFloating -> uiRoundnessShape()
            else -> bottomNavigationBarShape(uiRoundnessShape())
        }

        val nativeColor = navigationSurfaceColor(floating = isFloating && !useGlass)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .trackBottomNavigationForToasts(NavigationBarPosition.current().isBottomType, Dimensions.navigationBarHeight - 10.dp)
                .padding(bottom = if (isFloating) 2.dp else 0.dp)
                .shadow(elevation = if (isFloating && !useGlass) 8.dp else 0.dp, shape = roundedCornerShape)
                .standaloneTabBackground(useGlass, roundedCornerShape, nativeColor, glassSettings)
        ) {
            if (useGlass) {
                GlassNavigationTabs(
                    selectedIndex = tabIndex,
                    indices = tabIndices.toList(),
                    onTabChanged = onTabChanged,
                    settings = glassSettings.forArea(GlassArea.Nav),
                    vertical = false,
                    modifier = Modifier.fillMaxWidth().height(GlassNavigationBarHeight),
                    containerShape = roundedCornerShape,
                    drawContainer = unifiedTopSurface == null,
                    externalSurfaceBackdrop = unifiedTopSurface,
                ) {
                    CompositionLocalProvider(LocalIsManyButtons provides (buttonList.size > 5)) {
                        DrawButtons()
                    }
                }
            } else NativeTabRow(isFloating, scrollState)
        }
    }

    @Composable
    private fun NativeTabRow(isFloating: Boolean, scrollState: ScrollState) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxSize()
                .padding(horizontal = if (isFloating && buttonList.size > 5) 8.dp else 16.dp)
                .padding(vertical = if (isFloating) 6.dp else 0.dp)
                .padding(bottom = if (!isFloating) bottomPadding() else 0.dp)
                .then(if (!isFloating) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)) else Modifier)
                .horizontalScroll(scrollState),
            content = {
                val isManyButtons = buttonList.size > 5
                CompositionLocalProvider(LocalIsManyButtons provides isManyButtons) {
                    DrawButtons()
                }
            }
        )
    }
}
