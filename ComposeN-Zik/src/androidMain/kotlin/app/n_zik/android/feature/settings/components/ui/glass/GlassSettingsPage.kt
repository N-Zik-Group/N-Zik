package app.n_zik.android.feature.settings.components.ui.glass

import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.core.formatting.percentLabel
import app.n_zik.android.core.formatting.precisePercentLabel
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassRenderer
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.glassAmountKey
import app.n_zik.android.design.glass.policy.glassBlurKey
import app.n_zik.android.design.glass.policy.glassDepthEffectKey
import app.n_zik.android.design.glass.policy.glassDepthKey
import app.n_zik.android.design.glass.policy.glassDialogDimmingKey
import app.n_zik.android.design.glass.policy.glassDispersionKey
import app.n_zik.android.design.glass.policy.glassFilmKey
import app.n_zik.android.design.glass.policy.glassIndicatorOpacityKey
import app.n_zik.android.design.glass.policy.glassMenuDimmingKey
import app.n_zik.android.design.glass.policy.glassOptimizationEnabledKey
import app.n_zik.android.design.glass.policy.glassProfileDefaults
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.glassRimKey
import app.n_zik.android.design.glass.policy.glassTintStrengthKey
import app.n_zik.android.design.glass.policy.glassVibrancyKey
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.rememberGlassStore
import app.n_zik.android.design.pullrefresh.rememberPullRefreshOverlayInsetProvider
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.navigation.SettingsScrollToTop
import app.n_zik.android.feature.settings.components.common.navigation.rememberSettingsContentPadding
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsEntryResultRow
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchEmptyFeedback
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContentVisibility
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

// Effect controls adapted from Square GlassSettings (Convx Project, GPL-3.0); see NOTICE-square.txt.
@Composable
internal fun rememberGlassSearchResults(query: String): List<SettingsEntryTarget> {
    val context = LocalContext.current
    return remember(context, LocalConfiguration.current, query) {
        searchSettingsEntries(context, query).filter { it.cardTitleRes == R.string.glass_effect_title }
    }
}

/** Settings page with a live preview independent of the master switch. */
@Composable
fun GlassSettingsPage(target: String = "", onSearchTarget: ((String) -> Unit)? = null) {
    val host = LocalGlassMenuHost.current
    DisposableEffect(host) {
        val unregister = host?.registerStandaloneSettingsPage()
        onDispose { unregister?.invoke() }
    }
    GlassSettingsContent(pinPreview = true, target = target, searchEnabled = true, onSearchTarget = onSearchTarget)
}

@Composable
internal fun GlassSettingsContent(
    modifier: Modifier = Modifier,
    onboardingFooter: (@Composable () -> Unit)? = null,
    pinPreview: Boolean = false,
    target: String = "",
    searchEnabled: Boolean = false,
    onSearchTarget: ((String) -> Unit)? = null,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val search = rememberGlassSearchState(context, target, searchEnabled)
    val query = search.input.text
    val searching = searchEnabled && query.isNotBlank()
    val searchFocus = rememberSettingsSearchFocus(searchEnabled && search.focused, query.isBlank())

    val results = if (searching) rememberGlassSearchResults(query) else emptyList()
    if (searchEnabled) SettingsSearchEmptyFeedback(query, results.isEmpty())

    val registry = remember { SettingsTargetRegistry() }
    val scroll = rememberLazyListState()
    val config = rememberGlassSettings(GlassScope.Shared)

    GlassSearchTargetEffect(context, search, searching, registry, scroll, config)
    val store = rememberGlassStore()
    val floatingBackdrop = if (searchEnabled) rememberGlassFloatingActionBackdrop() else null
    val preview = config.copy(enabled = true)
    val renderer = glassRenderer(preview)
    val liquid = renderer != GlassRenderer.Tint
    val refractive = renderer == GlassRenderer.Refraction
    val ink = colorPalette().text

    val pagePadding = rememberGlassPagePadding(onboardingFooter != null)
    val previewPadding = rememberPreviewPadding(pagePadding)
    val visibleChromeInset = rememberGlassChromeInset(pinPreview, onboardingFooter != null)
    val topPadding = rememberPinnedTopPadding(pinPreview, visibleChromeInset)

    CompositionLocalProvider(LocalSettingsTargets provides registry) {
        BoxWithConstraints(modifier.fillMaxSize().background(colorPalette().background0).testTag("settings.glass").padding(topPadding)) {
            // Keep both panes readable while leaving room for controls in short landscape windows.
            val previewHeight = (maxHeight * .28f).coerceIn(24.dp, 166.dp)
            val controlsPadding = rememberControlsPadding(pagePadding, pinPreview, visibleChromeInset, previewHeight, maxHeight)
            Column(Modifier.fillMaxSize().glassFloatingActionContent(floatingBackdrop)) {
                if (pinPreview) {
                    Box(Modifier.padding(previewPadding)) {
                        GlassPreview(config, maxPaneHeight = previewHeight)
                    }
                }
                LazyColumn(
                    Modifier.weight(1f).testTag("settings.glass.controls"),
                    contentPadding = controlsPadding,
                    state = scroll,
                ) {
                    item("header", contentType = "header") {
                        if (searchEnabled) {
                            GlassSearchHeader(context, config, pinPreview, search, searchFocus)
                        } else {
                            GlassSettingsHeading(config, pinPreview)
                        }
                    }
                    if (searching) {
                        items(results, key = { "entry:${it.id}" }, contentType = { "entry" }) { result ->
                            SettingsEntryResultRow(
                                result = result,
                                surfaceTag = "settings.glass.result.entry.${result.id}",
                                rowTag = "settings.glass.entry.${result.id}",
                                modifier = Modifier.animateItem(),
                                onClick = {
                                    search.recordQuery()
                                    keyboard?.hide()
                                    focusManager.clearFocus(force = true)
                                    if (onSearchTarget != null) onSearchTarget(result.id)
                                    else search.selectTarget(result.id)
                                },
                            )
                        }
                        return@LazyColumn
                    }
                    glassSettingsGroups(
                        config, store, searchFocus, searchEnabled, search.pendingTarget, liquid, refractive, ink, onboardingFooter,
                    )
                }
            }
            if (searchEnabled) {
                GlassFloatingActions(floatingBackdrop) {
                    SettingsScrollToTop(scroll, modifier = Modifier.testTag("settings.glass.scrollToTop"))
                }
            }
        }
    }
}

private fun LazyListScope.settingsGroup(key: String, searchFocus: SettingsSearchFocus, content: @Composable () -> Unit) {
    item(key, contentType = "group") {
        Column(Modifier.animateItem().settingsSearchContentVisibility(searchFocus.contentAlpha)) { content() }
    }
}

private fun LazyListScope.glassSettingsGroups(
    config: GlassSettings,
    store: GlassStore,
    searchFocus: SettingsSearchFocus,
    searchEnabled: Boolean,
    pendingTarget: String,
    liquid: Boolean,
    refractive: Boolean,
    ink: Color,
    onboardingFooter: (@Composable () -> Unit)?,
) {
    val defaults = glassProfileDefaults(config.quality)
    settingsGroup("master", searchFocus) { UiGlassCard(showGroupHeading = searchEnabled) }
    settingsGroup("material", searchFocus) {
        GlassSection(R.string.glass_effect_group_material, searchEnabled) {
            OtherSwitchSettingEntry(
                title = stringResource(R.string.glass_effect_optimization_title),
                text = stringResource(R.string.glass_effect_optimization_description),
                isChecked = config.optimizationEnabled, icon = R.drawable.settings,
                onCheckedChange = { store.setBoolean(glassOptimizationEnabledKey, it) },
                modifier = Modifier.testTag("settings.glass.optimization").settingsSearchTarget("glass.optimization"),
            )
            OtherEnumValueSelectorSettingsEntry(
                title = stringResource(R.string.glass_effect_rendering_quality),
                icon = R.drawable.settings,
                selectedValue = config.quality,
                onValueSelected = store::setProfile,
                modifier = Modifier.testTag("settings.glass.quality").settingsSearchTarget("glass.quality"),
                valueText = { value -> stringResource(when (value) {
                    GlassQuality.Performance -> R.string.glass_effect_quality_fastest
                    GlassQuality.Balanced -> R.string.glass_effect_quality_balanced
                    GlassQuality.Quality -> R.string.glass_effect_quality_high
                }) },
            )
            SettingsEntryVisibility(visible = liquid) {
                GlassSlider("vibrancy", stringResource(R.string.glass_effect_color_vibrancy), config.vibrancy, defaults.vibrancy, 0f..2f, percentLabel((config.vibrancy * 50).roundToInt()), R.drawable.eye, inputScale = 50f) { store.setFloat(glassVibrancyKey, it) }
                GlassSlider("blur", stringResource(R.string.glass_effect_frost), config.blur, defaults.blur, 0f..24f, "${config.blur.roundToInt()} dp", R.drawable.drop_blur) { store.setFloat(glassBlurKey, it) }
            }
            GlassAvailabilityMessage(!liquid && config.quality == GlassQuality.Performance, R.string.glass_effect_quality_fastest_description, ink)
            GlassAvailabilityMessage(!liquid && config.quality != GlassQuality.Performance, R.string.glass_effect_unsupported, ink)
        }
    }
    settingsGroup("colour", searchFocus) {
        GlassSection(R.string.glass_effect_group_color, searchEnabled) {
            TintRow(config, onTint = store::setTint, onColor = store::setColor, onStrength = { store.setFloat(glassTintStrengthKey, it) })
            GlassSlider("film", stringResource(R.string.glass_effect_film), config.film, defaults.film, 0f..1f, percentLabel((config.film * 100).roundToInt()), R.drawable.droplet, inputScale = 100f) { store.setFloat(glassFilmKey, it) }
            GlassSlider("indicator", stringResource(R.string.glass_effect_active_tab_indicator), config.indicatorOpacity, defaults.indicatorOpacity, 0f..1f, percentLabel((config.indicatorOpacity * 100).roundToInt()), R.drawable.checkmark, inputScale = 100f) { store.setFloat(glassIndicatorOpacityKey, it) }
        }
    }
    settingsGroup("edges", searchFocus) {
        GlassSection(R.string.glass_effect_group_edges, searchEnabled) {
            GlassSlider("rim", stringResource(R.string.glass_effect_rim), config.rim, defaults.rim, 0f..1f, percentLabel((config.rim * 100).roundToInt()), R.drawable.sparkles, inputScale = 100f) { store.setFloat(glassRimKey, it) }
            SettingsEntryVisibility(visible = refractive) {
                GlassSlider("refractionDepth", stringResource(R.string.glass_effect_refraction_depth), config.depth, defaults.depth, 0f..1f, "${(config.depth * 48).roundToInt()} dp", R.drawable.sound_effect, inputScale = 48f) { store.setFloat(glassDepthKey, it) }
                GlassSlider("refractionAmount", stringResource(R.string.glass_effect_refraction_amount), config.amount, defaults.amount, 0f..1f, "${(config.amount * 48).roundToInt()} dp", R.drawable.resize, inputScale = 48f) { store.setFloat(glassAmountKey, it) }
                GlassSwitch("dispersion", R.string.glass_effect_dispersion, config.dispersion, R.drawable.color_palette) { store.setBoolean(glassDispersionKey, it) }
                GlassSwitch("depth", R.string.glass_effect_depth_enabled, config.depthEffect, R.drawable.sort_grid) { store.setBoolean(glassDepthEffectKey, it) }
            }
            GlassAvailabilityMessage(liquid && !refractive, R.string.glass_effect_refraction_unsupported, ink)
        }
    }
    settingsGroup("readability", searchFocus) {
        GlassSection(R.string.glass_effect_group_readability, searchEnabled) {
            GlassSlider("dialogDimming", stringResource(R.string.glass_effect_dialog_dimming), config.dialogDimming, defaults.dialogDimming, 0f..1f, precisePercentLabel(config.dialogDimming), R.drawable.eye_off, inputScale = 100f) { store.setFloat(glassDialogDimmingKey, it) }
            GlassSlider("menuDimming", stringResource(R.string.glass_effect_menu_dimming), config.menuDimming, defaults.menuDimming, 0f..1f, precisePercentLabel(config.menuDimming), R.drawable.menu, inputScale = 100f) { store.setFloat(glassMenuDimmingKey, it) }
        }
    }
    settingsGroup("interactions", searchFocus) { GlassInteractionSettingsCard(config, store, showGroupHeading = searchEnabled) }
    GlassDestinationGroup.entries.forEach { group ->
        settingsGroup("destination.${group.name}", searchFocus) {
            GlassDestinationCard(group, config, store, pendingTarget, showGroupHeading = searchEnabled)
        }
    }
    onboardingFooter?.let { footer ->
        item("onboarding.footer", contentType = "footer") { footer() }
    }
}

@Composable
private fun rememberGlassPagePadding(onboarding: Boolean): PaddingValues =
    if (onboarding) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    else rememberSettingsContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer + 24.dp))

@Composable
private fun rememberGlassChromeInset(pinPreview: Boolean, onboarding: Boolean): () -> Dp =
    if (pinPreview && !onboarding) rememberPullRefreshOverlayInsetProvider()
    else remember { { 0.dp } }

@Composable
private fun rememberPreviewPadding(pagePadding: PaddingValues): PaddingValues {
    return remember(pagePadding) {
        object : PaddingValues by pagePadding {
            override fun calculateTopPadding() = 0.dp
            override fun calculateBottomPadding() = 0.dp
        }
    }
}

@Composable
private fun rememberPinnedTopPadding(pinPreview: Boolean, visibleChromeInset: () -> Dp): PaddingValues {
    return remember(visibleChromeInset, pinPreview) {
        object : PaddingValues {
            override fun calculateTopPadding() = if (pinPreview) visibleChromeInset() else 0.dp
            override fun calculateBottomPadding() = 0.dp
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
        }
    }
}

@Composable
private fun rememberControlsPadding(
    pagePadding: PaddingValues,
    pinPreview: Boolean,
    visibleChromeInset: () -> Dp,
    previewHeight: Dp,
    maxHeight: Dp,
): PaddingValues {
    // Reserve hidden chrome space so the list end does not clamp the scroll position.
    val hiddenChrome = if (pinPreview)
        (pagePadding.calculateTopPadding() - visibleChromeInset()).coerceAtLeast(0.dp) else 0.dp
    val expandedPreviewHeight = ((maxHeight - hiddenChrome).coerceAtLeast(0.dp) * .28f)
        .coerceIn(24.dp, 166.dp)
    val scrollTailReserve = (hiddenChrome - (previewHeight - expandedPreviewHeight)).coerceAtLeast(0.dp)
    return remember(pagePadding, pinPreview, scrollTailReserve) {
        object : PaddingValues by pagePadding {
            override fun calculateTopPadding() = if (pinPreview) 0.dp else pagePadding.calculateTopPadding()
            override fun calculateBottomPadding() = pagePadding.calculateBottomPadding() + scrollTailReserve
        }
    }
}
