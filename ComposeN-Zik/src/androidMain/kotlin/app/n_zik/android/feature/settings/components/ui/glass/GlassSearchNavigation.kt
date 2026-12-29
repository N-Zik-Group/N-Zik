package app.n_zik.android.feature.settings.components.ui.glass

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import app.n_zik.android.R
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.glassTint
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.android.feature.search.components.history.SearchHistorySection
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.search.components.history.rememberSearchHistory
import app.n_zik.android.feature.search.components.motion.SearchHeaderVisibility
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.feature.settings.components.common.search.SettingsSearchFocus
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetRegistry
import app.n_zik.android.feature.settings.components.common.search.filterSettingsSearchHistory

internal class GlassSearchState(
    private val context: Context,
    input: MutableState<TextFieldValue>,
    focused: MutableState<Boolean>,
    requestedTarget: MutableState<String>,
    targetHandled: MutableState<Boolean>,
    val history: MutableState<List<String>>?,
) {
    var input by input
    var focused by focused
    var requestedTarget by requestedTarget
    var targetHandled by targetHandled
    val pendingTarget: String get() = requestedTarget.takeUnless { targetHandled }.orEmpty()

    fun recordQuery() {
        history?.value = SearchHistoryStore.record(context.preferences, SearchHistoryStore.PAGE_SETTINGS_GLASS, input.text)
    }

    fun selectTarget(id: String) {
        input = TextFieldValue("")
        targetHandled = false
        requestedTarget = id
    }
}

@Composable
internal fun rememberGlassSearchState(
    context: Context,
    target: String,
    searchEnabled: Boolean,
): GlassSearchState {
    val searchInput = rememberSaveable(target, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    val searchFocused = remember { mutableStateOf(false) }
    val requestedTarget = rememberSaveable(target) { mutableStateOf(target) }
    val searchTargetHandled = rememberSaveable(target) { mutableStateOf(false) }
    val historyPage = SearchHistoryStore.PAGE_SETTINGS_GLASS
    val history = if (searchEnabled) {
        val historyPaused by rememberPreference(pauseSearchHistoryKey, false)
        rememberSearchHistory(historyPage, historyPaused)
    } else null
    return remember(context, searchInput, searchFocused, requestedTarget, searchTargetHandled, history) {
        GlassSearchState(context, searchInput, searchFocused, requestedTarget, searchTargetHandled, history)
    }
}

@Composable
internal fun GlassSearchHeader(
    context: Context,
    config: GlassSettings,
    pinPreview: Boolean,
    search: GlassSearchState,
    searchFocus: SettingsSearchFocus,
) {
    val historyPage = SearchHistoryStore.PAGE_SETTINGS_GLASS
    Column {
        SearchHeaderVisibility(searchFocus.titleVisible) {
            GlassSettingsHeading(config, pinPreview)
        }
        UnifiedSearchBar(
            input = search.input,
            onInputChanged = {
                search.input = it
                if (it.text.isNotBlank()) search.requestedTarget = ""
            },
            placeholderRes = R.string.settings_global_search_hint,
            modifier = Modifier.padding(searchFocus.barPadding),
            baseSurface = colorPalette().background1,
            onClear = { search.input = TextFieldValue("") },
            onSearch = search::recordQuery,
            onFocused = { search.focused = it },
            textFieldTestTag = "settings.glass.search",
        )
        search.history?.let { state ->
            val matches = filterSettingsSearchHistory(state.value, search.input.text)
            SearchHistorySection(
                visible = search.focused && matches.isNotEmpty(),
                queries = matches,
                allQueries = state.value,
                onQueryClick = {
                    search.input = TextFieldValue(it)
                    search.requestedTarget = ""
                    search.recordQuery()
                },
                onQueryDelete = { state.value = SearchHistoryStore.delete(context.preferences, historyPage, it) },
                onQueryDeleteAll = { state.value = SearchHistoryStore.deleteAll(context.preferences, historyPage) },
            )
        }
    }
}

private fun unavailableGlassTargetMessage(
    context: Context,
    option: GlassSearchOption,
    targetId: String,
    config: GlassSettings,
    hasTint: Boolean,
    unavailableMessage: String,
): String {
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
    return when {
        requirement != null -> context.getString(R.string.settings_target_prerequisite, requirement)
        targetId == "glass.tintStrength" && !hasTint ->
            context.getString(R.string.glass_effect_tint_strength_requires_color)
        else -> unavailableMessage
    }
}

private fun interactionPrerequisite(pendingTarget: String, config: GlassSettings): GlassSearchOption? {
    return when (pendingTarget) {
        "glass.ripple.intensity", "glass.ripple.size" -> "glass.ripple.enabled".takeUnless { config.rippleEnabled }
        "glass.jelly.intensity" -> "glass.jelly.enabled".takeUnless { config.jellyEnabled }
        else -> null
    }?.let(::glassSearchOption)
}

private fun resolveGlassSearchTarget(
    context: Context,
    option: GlassSearchOption,
    interactionPrerequisite: GlassSearchOption?,
    targetId: String,
    found: Boolean,
    config: GlassSettings,
    hasTint: Boolean,
    unavailableMessage: String,
    showMessage: (String) -> Unit,
): String? {
    return if (interactionPrerequisite != null) {
        val label = context.getString(interactionPrerequisite.target.labelRes)
        val enabled = context.getString(R.string.common_state_on)
        showMessage(context.getString(R.string.settings_target_prerequisite, "$label › $enabled"))
        targetId
    } else if (found) targetId else {
        showMessage(unavailableGlassTargetMessage(context, option, targetId, config, hasTint, unavailableMessage))
        option.fallback
    }
}

@Composable
internal fun GlassSearchTargetEffect(
    context: Context,
    search: GlassSearchState,
    searching: Boolean,
    registry: SettingsTargetRegistry,
    scroll: LazyListState,
    config: GlassSettings,
) {
    val pendingTarget = search.pendingTarget
    val hasTint = glassTint(config).isSpecified
    val showMessage = LocalSettingsSearchMessage.current
    val unavailableMessage = stringResource(R.string.settings_target_unavailable)
    LaunchedEffect(search.requestedTarget) {
        val option = glassSearchOption(pendingTarget)
        if (option == null || searching) return@LaunchedEffect
        val interactionPrerequisite = interactionPrerequisite(pendingTarget, config)
        val targetId = interactionPrerequisite?.target?.id ?: option.target.id
        val keys = listOf("header") + GlassSearchOptions.map { it.section }.distinct()
        scroll.scrollToItem(0)
        scroll.animateScrollToItem(keys.indexOf(option.section))
        // Expanded cards animate into layout before registering their exact control.
        val found = withTimeoutOrNull(1500) {
            snapshotFlow { registry.targets[targetId] }.first { it != null }
        }
        val resolved = resolveGlassSearchTarget(
            context, option, interactionPrerequisite, targetId, found != null, config, hasTint, unavailableMessage, showMessage,
        )
        if (resolved == null) {
            search.targetHandled = true
            return@LaunchedEffect
        }
        if (found == null && option.fallback == "glass.quality") scroll.animateScrollToItem(keys.indexOf("material"))
        withFrameNanos { }
        val requester = withTimeoutOrNull(1500) {
            snapshotFlow { registry.targets[resolved] }.first { it != null }
        }
        requester?.bringIntoView()
        search.targetHandled = true
        if (requester != null) registry.blink(resolved)
    }
}
