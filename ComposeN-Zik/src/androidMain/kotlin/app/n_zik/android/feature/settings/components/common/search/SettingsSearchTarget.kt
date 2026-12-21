package app.n_zik.android.feature.settings.components.common.search

import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import app.n_zik.android.design.dialog.common.frame.Dialog
import app.n_zik.android.feature.settings.components.common.controls.CardCategoryLabel
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSectionDivider
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.index.settingsNestedDialog
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

internal val SettingsTargetHighlighted = SemanticsPropertyKey<Boolean>("SettingsTargetHighlighted")
internal val SettingsTargetId = SemanticsPropertyKey<String>("SettingsTargetId")

internal class SettingsTargetRegistry {
    val targets = mutableStateMapOf<String, BringIntoViewRequester>()
    var highlighted by mutableStateOf<String?>(null)
    var nestedTarget by mutableStateOf<SettingsEntryTarget?>(null)
    var sheetTarget by mutableStateOf<String?>(null)
    var storageProfileTarget by mutableStateOf<ProfileStorageIdentity?>(null)
    var storageEntryTarget by mutableStateOf<String?>(null)
    var storageCleanupOpened by mutableStateOf(false)
    private var pulseGeneration = 0

    suspend fun blink(id: String) {
        val generation = ++pulseGeneration
        try {
            repeat(4) {
                highlighted = id
                delay(400)
                highlighted = null
                delay(200)
            }
        } finally {
            if (generation == pulseGeneration) highlighted = null
        }
    }
}

internal val LocalSettingsTargets = staticCompositionLocalOf<SettingsTargetRegistry?> { null }
internal val LocalSettingsStorageSelection = staticCompositionLocalOf<MutableState<ProfileStorageIdentity?>?> { null }
internal val SettingsStorageSelectionSaver = listSaver<ProfileStorageIdentity?, String>(
    save = { identity -> identity?.let { listOf(it.id, it.generation) }.orEmpty() },
    restore = { values -> if (values.size == 2) ProfileStorageIdentity(values[0], values[1]) else null },
)
internal val LocalSettingsResetScope = staticCompositionLocalOf<Int?> { null }

@Composable
internal fun settingsTargetHighlightStrength(highlighted: Boolean): Float {
    val strength by animateFloatAsState(
        targetValue = if (highlighted) 0.22f else 0f,
        animationSpec = tween(160),
        label = "settingsTargetPulse",
    )
    return strength
}

/** Keeps a search request inside its owning dialog and consumes it on dismissal. */
@Composable
internal fun SettingsDialogSearchScope(dialog: Dialog, content: @Composable () -> Unit) {
    val registry = LocalSettingsTargets.current
    val target = registry?.nestedTarget
    val ownsRequest = target?.nestedDestination?.let { settingsNestedDialog(it.dialogId) === dialog } == true
    LaunchedEffect(target?.id, dialog.isActive) {
        if (ownsRequest && !dialog.isActive && registry?.nestedTarget === target) {
            registry?.nestedTarget = null
        }
    }
    CompositionLocalProvider(LocalSettingsTargets provides registry.takeIf { ownsRequest }) {
        content()
    }
}

/** Reuses the native section heading while exposing its own search destination. */
@Composable
internal fun SearchableSettingsSectionHeading(@StringRes title: Int, id: String, showDivider: Boolean = true) {
    Column(Modifier.settingsSearchTarget(id)) {
        if (showDivider) SettingsCardSectionDivider()
        CardCategoryLabel(stringResource(title))
    }
}

/** A stable target on the actual setting row; never requests input focus or changes preferences. */
@Composable
fun Modifier.settingsSearchTarget(id: String): Modifier {
    val registry = LocalSettingsTargets.current ?: return this
    val requester = remember(id) { BringIntoViewRequester() }
    DisposableEffect(registry, id) {
        onDispose { if (registry.targets[id] === requester) registry.targets.remove(id) }
    }
    val shape = uiRoundnessShape()
    val painted = if (id.startsWith("card.")) this else {
        val highlight = colorPalette().accent.copy(alpha = settingsTargetHighlightStrength(registry.highlighted == id))
        clip(shape).background(highlight, shape)
    }
    return painted.testTag("settings.target.$id")
        .semantics {
            this[SettingsTargetId] = id
            this[SettingsTargetHighlighted] = registry.highlighted == id
        }
        .bringIntoViewRequester(requester)
        .onGloballyPositioned { coordinates ->
            if (coordinates.size.width > 0 && coordinates.size.height > 0) registry.targets[id] = requester
            else if (registry.targets[id] === requester) registry.targets.remove(id)
        }
}
