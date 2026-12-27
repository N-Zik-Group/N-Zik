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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

import app.n_zik.android.R
import app.n_zik.android.core.formatting.percentLabel
import app.n_zik.android.core.formatting.precisePercentLabel
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassRenderer
import app.n_zik.android.design.glass.policy.GlassScope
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
import app.n_zik.android.design.glass.policy.glassTint
import app.n_zik.android.design.glass.policy.glassTintStrengthKey
import app.n_zik.android.design.glass.policy.glassVibrancyKey
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.rememberGlassStore
import app.n_zik.android.design.pullrefresh.rememberPullRefreshOverlayInsetProvider
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.search.components.motion.SearchHeaderVisibility
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.navigation.SettingsScrollToTop
import app.n_zik.android.feature.settings.components.common.navigation.rememberSettingsContentPadding
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsTargets
import app.n_zik.android.feature.settings.components.common.search.SettingsEntryResultRow
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchEmptyFeedback
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.feature.settings.components.common.search.filterSettingsSearchHistory
import app.n_zik.android.feature.settings.components.common.search.rememberSettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.common.search.settingsSearchContentVisibility
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

// Effect controls adapted from Square GlassSettings (Convx Project, GPL-3.0); see NOTICE-square.txt.
/** Dedicated native settings page with a live preview independent of the master switch. */
@Composable
internal fun rememberGlassSearchResults(query: String): List<SettingsEntryTarget> {
    val context = LocalContext.current
    return remember(context, LocalConfiguration.current, query) {
        searchSettingsEntries(context, query).filter { it.cardTitleRes == R.string.glass_effect_title }
    }
}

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
    var searchInput by rememberSaveable(target, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    var searchFocused by remember { mutableStateOf(false) }
    var requestedTarget by rememberSaveable(target) { mutableStateOf(target) }
    var searchTargetHandled by rememberSaveable(target) { mutableStateOf(false) }
    val pendingTarget = requestedTarget.takeUnless { searchTargetHandled }.orEmpty()
    val query = searchInput.text
    val historyPage = SearchHistoryStore.PAGE_SETTINGS_GLASS
    val history = if (searchEnabled) {
        val historyPaused by rememberPreference(pauseSearchHistoryKey, false)
        rememberSearchHistory(historyPage, historyPaused)
    } else null
    fun recordQuery() {
        history?.value = SearchHistoryStore.record(context.preferences, historyPage, searchInput.text)
    }
    val searching = searchEnabled && query.isNotBlank()
    val searchFocus = rememberSettingsSearchFocus(searchEnabled && searchFocused, query.isBlank())
    fun LazyListScope.settingsGroup(key: String, content: @Composable () -> Unit) {
        item(key, contentType = "group") {
            Column(Modifier.animateItem().settingsSearchContentVisibility(searchFocus.contentAlpha)) { content() }
        }
    }
    val results = if (searching) rememberGlassSearchResults(query) else emptyList()
    if (searchEnabled) SettingsSearchEmptyFeedback(query, results.isEmpty())

    val registry = remember { SettingsTargetRegistry() }
    val scroll = rememberLazyListState()
    val config = rememberGlassSettings(GlassScope.Shared)
    val defaults = glassProfileDefaults(config.quality)
    val hasTint = glassTint(config).isSpecified
    val showMessage = LocalSettingsSearchMessage.current
    val unavailableMessage = stringResource(R.string.settings_target_unavailable)
    LaunchedEffect(requestedTarget) {
        val option = glassSearchOption(pendingTarget)
        if (option == null || searching) return@LaunchedEffect
        val interactionPrerequisite = when (pendingTarget) {
            "glass.ripple.intensity", "glass.ripple.size" -> "glass.ripple.enabled".takeUnless { config.rippleEnabled }
            "glass.jelly.intensity" -> "glass.jelly.enabled".takeUnless { config.jellyEnabled }
            else -> null
        }?.let(::glassSearchOption)
        val targetId = interactionPrerequisite?.target?.id ?: option.target.id
        val keys = listOf("header") + GlassSearchOptions.map { it.section }.distinct()
        scroll.scrollToItem(0)
        scroll.animateScrollToItem(keys.indexOf(option.section))
        // Expanded cards animate into layout before registering their exact control.
        val found = withTimeoutOrNull(1500) {
            snapshotFlow { registry.targets[targetId] }.first { it != null }
        }
        val resolved = if (interactionPrerequisite != null) {
            val label = context.getString(interactionPrerequisite.target.labelRes)
            val enabled = context.getString(R.string.common_state_on)
            showMessage(context.getString(R.string.settings_target_prerequisite, "$label › $enabled"))
            targetId
        } else if (found != null) targetId else {
            val requirement = when {
                option.requiredTintSource != null -> {
                    val label = context.getString(R.string.glass_effect_tint_source)
                    val choice = context.getString(option.requiredTintSource.labelRes())
                    "$label › $choice"
                }
                option.fallback == "glass.quality" && config.quality == GlassQuality.Performance &&
                    isGlassSearchLabelSupported(context, option.target.labelRes) -> {
                    val label = context.getString(R.string.glass_effect_rendering_quality)
                    val balanced = context.getString(R.string.glass_effect_quality_balanced)
                    val high = context.getString(R.string.glass_effect_quality_high)
                    "$label › $balanced / $high"
                }
                else -> null
            }
            val message = when {
                requirement != null -> context.getString(R.string.settings_target_prerequisite, requirement)
                targetId == "glass.tintStrength" && !hasTint ->
                    context.getString(R.string.glass_effect_tint_strength_requires_color)
                else -> unavailableMessage
            }
            showMessage(message)
            option.fallback ?: run {
                searchTargetHandled = true
                return@LaunchedEffect
            }
        }
        if (found == null && option.fallback == "glass.quality") scroll.animateScrollToItem(keys.indexOf("material"))
        withFrameNanos { }
        val requester = withTimeoutOrNull(1500) {
            snapshotFlow { registry.targets[resolved] }.first { it != null }
        }
        requester?.bringIntoView()
        searchTargetHandled = true
        if (requester != null) registry.blink(resolved)
    }
    val store = rememberGlassStore()
    val floatingBackdrop = if (searchEnabled) rememberGlassFloatingActionBackdrop() else null
    val preview = config.copy(enabled = true)
    val renderer = glassRenderer(preview)
    val liquid = renderer != GlassRenderer.Tint
    val refractive = renderer == GlassRenderer.Refraction
    val ink = colorPalette().text
    val pagePadding = if (onboardingFooter != null) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
        else rememberSettingsContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer + 24.dp))
    val previewPadding = remember(pagePadding) {
        object : PaddingValues by pagePadding {
            override fun calculateTopPadding() = 0.dp
            override fun calculateBottomPadding() = 0.dp
        }
    }
    // A pinned surface follows visible chrome, whereas scrolling content keeps its initial reserve.
    val visibleChromeInset = if (pinPreview && onboardingFooter == null) {
        rememberPullRefreshOverlayInsetProvider()
    } else {
        remember { { 0.dp } }
    }
    val topPadding = remember(visibleChromeInset, pinPreview) {
        object : PaddingValues {
            override fun calculateTopPadding() = if (pinPreview) visibleChromeInset() else 0.dp
            override fun calculateBottomPadding() = 0.dp
            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
        }
    }

    CompositionLocalProvider(LocalSettingsTargets provides registry) {
        BoxWithConstraints(modifier.fillMaxSize().background(colorPalette().background0).testTag("settings.glass").padding(topPadding)) {
            // Keep both panes readable while leaving room for controls in short landscape windows.
            val previewHeight = (maxHeight * .28f).coerceIn(24.dp, 166.dp)
            // Reserve hidden chrome space so the list end does not clamp the scroll position.
            val hiddenChrome = if (pinPreview)
                (pagePadding.calculateTopPadding() - visibleChromeInset()).coerceAtLeast(0.dp) else 0.dp
            val expandedPreviewHeight = ((maxHeight - hiddenChrome).coerceAtLeast(0.dp) * .28f)
                .coerceIn(24.dp, 166.dp)
            val scrollTailReserve = (hiddenChrome - (previewHeight - expandedPreviewHeight)).coerceAtLeast(0.dp)
            val controlsPadding = remember(pagePadding, pinPreview, scrollTailReserve) {
                object : PaddingValues by pagePadding {
                    override fun calculateTopPadding() = if (pinPreview) 0.dp else pagePadding.calculateTopPadding()
                    override fun calculateBottomPadding() = pagePadding.calculateBottomPadding() + scrollTailReserve
                }
            }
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
                            Column {
                                SearchHeaderVisibility(searchFocus.titleVisible) {
                                    GlassSettingsHeading(config, pinPreview)
                                }
                                UnifiedSearchBar(
                                    input = searchInput,
                                    onInputChanged = {
                                        searchInput = it
                                        if (it.text.isNotBlank()) requestedTarget = ""
                                    },
                                    placeholderRes = R.string.settings_global_search_hint,
                                    modifier = Modifier.padding(searchFocus.barPadding),
                                    baseSurface = colorPalette().background1,
                                    onClear = { searchInput = TextFieldValue("") },
                                    onSearch = ::recordQuery,
                                    onFocused = { searchFocused = it },
                                    textFieldTestTag = "settings.glass.search",
                                )
                                history?.let { state ->
                                    val matches = filterSettingsSearchHistory(state.value, query)
                                    SearchHistorySection(
                                        visible = searchFocused && matches.isNotEmpty(),
                                        queries = matches,
                                        allQueries = state.value,
                                        onQueryClick = {
                                            searchInput = TextFieldValue(it)
                                            requestedTarget = ""
                                            recordQuery()
                                        },
                                        onQueryDelete = { state.value = SearchHistoryStore.delete(context.preferences, historyPage, it) },
                                        onQueryDeleteAll = { state.value = SearchHistoryStore.deleteAll(context.preferences, historyPage) },
                                    )
                                }
                            }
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
                                    recordQuery()
                                    keyboard?.hide()
                                    focusManager.clearFocus(force = true)
                                    if (onSearchTarget != null) {
                                        onSearchTarget(result.id)
                                    } else {
                                        searchInput = TextFieldValue("")
                                        searchTargetHandled = false
                                        requestedTarget = result.id
                                    }
                                },
                            )
                        }
                        return@LazyColumn
                    }
                    settingsGroup("master") { UiGlassCard(showGroupHeading = searchEnabled) }
                    settingsGroup("material") {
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
                    settingsGroup("colour") {
                        GlassSection(R.string.glass_effect_group_color, searchEnabled) {
                            TintRow(config, onTint = store::setTint, onColor = store::setColor, onStrength = { store.setFloat(glassTintStrengthKey, it) })
                            GlassSlider("film", stringResource(R.string.glass_effect_film), config.film, defaults.film, 0f..1f, percentLabel((config.film * 100).roundToInt()), R.drawable.droplet, inputScale = 100f) { store.setFloat(glassFilmKey, it) }
                            GlassSlider("indicator", stringResource(R.string.glass_effect_active_tab_indicator), config.indicatorOpacity, defaults.indicatorOpacity, 0f..1f, percentLabel((config.indicatorOpacity * 100).roundToInt()), R.drawable.checkmark, inputScale = 100f) { store.setFloat(glassIndicatorOpacityKey, it) }
                        }
                    }
                    settingsGroup("edges") {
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
                    settingsGroup("readability") {
                        GlassSection(R.string.glass_effect_group_readability, searchEnabled) {
                            GlassSlider("dialogDimming", stringResource(R.string.glass_effect_dialog_dimming), config.dialogDimming, defaults.dialogDimming, 0f..1f, precisePercentLabel(config.dialogDimming), R.drawable.eye_off, inputScale = 100f) { store.setFloat(glassDialogDimmingKey, it) }
                            GlassSlider("menuDimming", stringResource(R.string.glass_effect_menu_dimming), config.menuDimming, defaults.menuDimming, 0f..1f, precisePercentLabel(config.menuDimming), R.drawable.menu, inputScale = 100f) { store.setFloat(glassMenuDimmingKey, it) }
                        }
                    }
                    settingsGroup("interactions") { GlassInteractionSettingsCard(config, store, showGroupHeading = searchEnabled) }
                    GlassDestinationGroup.entries.forEach { group ->
                        settingsGroup("destination.${group.name}") {
                            GlassDestinationCard(group, config, store, pendingTarget, showGroupHeading = searchEnabled)
                        }
                    }
                    onboardingFooter?.let { footer ->
                        item("onboarding.footer", contentType = "footer") { footer() }
                    }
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
