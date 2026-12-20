package app.n_zik.android.components.ui.screens.home.header

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints

import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.navigation.header.appHeaderOverlayTopPx
import app.n_zik.android.components.navigation.header.headerScrollOpacity
import app.n_zik.android.components.navigation.nav.topNavigationBarShape
import app.n_zik.android.components.navigation.header.navigationStatusColor
import app.n_zik.android.components.player.miniplayer.TOP_NAV_BAR_HEIGHT
import app.n_zik.android.ui.styling.uiRoundnessShape

@Composable
internal fun HomeTopContentCover(
    sharedHomeGlass: SharedHomeHeaderGlass?,
    glassSettings: GlassSettings,
    pageBackdrop: LayerBackdrop,
    headerRowHeightPx: Float,
    statusBarTopPx: Float,
    topBarOffsetState: State<Float>,
    homeTopMiniAnchor: HomeTopMiniPlayerAnchorState?,
    showCompactCover: Boolean,
    navigationProgress: () -> Float,
) {
   if (sharedHomeGlass != null) {
       SharedHomeHeaderPane(
           shared = sharedHomeGlass,
           settings = glassSettings,
           filmColor = colorPalette().background0,
           shape = topNavigationBarShape(uiRoundnessShape()),
           heightPx = {
               val headerBottom = appHeaderOverlayTopPx(
                   headerRowHeightPx, statusBarTopPx, topBarOffsetState.value,
               ).toInt()
               sharedHomeGlassTransitionHeight(
                   maxOf(headerBottom, sharedHomeGlass.navigationBottomPx),
                   sharedHomeGlass.expandedBottomPx().coerceAtLeast(headerBottom),
                   sharedHomeGlass.expansion.value,
               )
           },
           opacity = {
               val headerOpacity = headerScrollOpacity(
                   statusBarTopPx, headerRowHeightPx, topBarOffsetState.value,
               )
               val homeOpacity = sharedHomeGlass.panelVisibility() * sharedHomeGlass.expansion.value
               if (sharedHomeGlass.topNavigation && sharedHomeGlass.navigationBottomPx > 0) 1f
               else maxOf(headerOpacity, homeOpacity)
           },
           source = pageBackdrop,
           upperFilmColor = if (sharedHomeGlass.topNavigation) navigationStatusColor(glassSettings) else null,
           upperHeightPx = { sharedHomeGlass.navigationBottomPx },
       )
       for (toolbar in sharedHomeGlass.toolbars) key(toolbar) {
           SharedHomeHeaderToolbar(
               toolbar = { toolbar.backdrop },
               tabProgress = toolbar.tabProgress,
               routeProgress = toolbar.routeProgress,
               headerBottomPx = {
                   val headerBottom = appHeaderOverlayTopPx(
                       headerRowHeightPx, statusBarTopPx, topBarOffsetState.value,
                   ).toInt()
                   maxOf(headerBottom, sharedHomeGlass.navigationBottomPx)
               },
           )
       }
   }
   if (showCompactCover && sharedHomeGlass == null &&
       !glassSettings.usesGlassMaterial(GlassArea.Nav)
   ) {
       Box(Modifier.fillMaxWidth()
           .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
           .layout { measurable, constraints ->
           val navigationBottom = appHeaderOverlayTopPx(
               headerRowHeightPx, statusBarTopPx, topBarOffsetState.value,
           ) + TOP_NAV_BAR_HEIGHT.toPx()
           val miniBottom = homeTopMiniAnchor?.headerTopInset()?.toPx() ?: 0f
           val coverHeight = maxOf(navigationBottom, miniBottom).toInt()
               .coerceIn(0, constraints.maxHeight)
           val cover = measurable.measure(Constraints.fixed(constraints.maxWidth, coverHeight))
           layout(cover.width, cover.height) { cover.place(0, 0) }
       }.graphicsLayer {
           alpha = 1f - navigationProgress().coerceIn(0f, 1f)
       }.background(colorPalette().background0))
   }
}
