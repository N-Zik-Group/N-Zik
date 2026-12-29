package app.n_zik.android.feature.home.screen.shortcuts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.components.ui.screens.home.shortcuts.HOME_SHORTCUTS_KEY
import app.n_zik.android.components.ui.screens.home.shortcuts.HomeShortcut
import app.n_zik.android.components.ui.screens.home.shortcuts.QUICK_ACCESS_SIZE
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutConfig
import app.n_zik.android.components.ui.screens.home.shortcuts.ShortcutMode
import app.n_zik.android.components.ui.screens.home.shortcuts.currentPin
import app.n_zik.android.components.ui.screens.home.shortcuts.forOwner
import app.n_zik.android.components.ui.screens.home.shortcuts.saveShortcuts
import app.n_zik.android.components.ui.screens.home.shortcuts.shortcutCollections
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.metadata.displayTitle
import app.n_zik.android.data.recommendations.HomeAccountIdentity
import app.n_zik.android.data.recommendations.currentHomeAccountIdentity
import app.n_zik.android.data.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.pauseListenHistoryKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.selection.ToggleItem
import app.n_zik.android.design.dialog.common.selection.ToggleListDialog
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.items.ExplicitBadge
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.home.screen.activity.HomeActivityData
import app.n_zik.android.feature.home.screen.activity.allowedTitle
import app.n_zik.android.feature.home.screen.activity.homeActivityFlow
import app.n_zik.android.feature.home.screen.activity.homeShortcuts
import app.n_zik.android.feature.search.components.bar.UnifiedSearchBar
import app.n_zik.innertube.Innertube

@Composable
internal fun ShortcutEditor(
    profile: String,
    config: ShortcutConfig,
    replace: String? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val parental by rememberPreference(parentalControlEnabledKey, false)
    var draft by remember(profile) { mutableStateOf(config) }
    var unchecked by remember(profile) { mutableStateOf(emptySet<String>()) }
    var restoring by remember(profile) { mutableStateOf(false) }
    var modePicker by remember(profile) { mutableStateOf(false) }
    var replacing by remember(profile) { mutableStateOf(replace) }
    var choosing by remember(profile) { mutableStateOf(replace != null) }
    val destinations = remember(context) { context.builtInShortcuts() }
    val generation by Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
    val account = remember(generation, encryptedPreferencesUpdateTrigger) { currentHomeAccountIdentity() }
    val owner = remember(account) { account.shortcutOwner() }
    val selecting = restoring || choosing
    val choices = if (selecting || draft.pins.isNotEmpty()) {
        rememberShortcutOptions(profile, destinations, parental, account, draft, selecting)
    } else null
    val known = remember(choices, destinations, owner) {
        (choices?.items ?: destinations).associate { it.key to it.forOwner(owner) }
    }
    if (restoring) {
        RestoreShortcuts(
            profile, account, draft.hidden, draft.applyRemovals(unchecked), known,
            onRestore = { keys, available ->
                if (keys.isNotEmpty()) {
                    draft = draft.applyRemovals(unchecked).restore(keys, available, parental)
                    unchecked = emptySet()
                }
            },
            onDismiss = { restoring = false },
        )
        return
    }
    if (modePicker) {
        ValueSelectorDialog(
            title = stringResource(R.string.home_shortcuts_mode),
            selectedValue = draft.mode,
            values = ShortcutMode.entries,
            valueText = { stringResource(it.label) },
            onValueSelected = { draft = draft.copy(mode = it) },
            onDismiss = { modePicker = false },
        )
        return
    }
    if (choosing) {
        ShortcutChoices(
            choices, draft.pins,
            title = stringResource(if (replacing == null) R.string.home_shortcuts_add else R.string.recommendations_replace_shortcut),
            onChoose = {
                draft = draft.applyRemovals(unchecked).pin(it.forOwner(owner), replacing)
                unchecked = emptySet()
                choosing = false
            },
            onDismiss = { choosing = false },
        )
        return
    }
    val pins = draft.editablePins()
    val count = pins.count { it.key !in unchecked }
    ToggleListDialog(
        frameTitle = stringResource(R.string.recommendations_quick_access),
        items = pins.map { it.editorToggle(known, owner, parental) },
        checkedStatesOverride = pins.map { it.key !in unchecked },
        onCheckedChange = { index, checked ->
            val key = pins[index].key
            unchecked = if (checked) unchecked - key else unchecked + key
        },
        onMove = { from, to ->
            val start = draft.pins.indexOfFirst { it.key == from }
            val end = draft.pins.indexOfFirst { it.key == to }
            draft = draft.move(start, end - start)
        },
        onDismiss = onDismiss,
        onReset = {
            draft = ShortcutConfig()
            unchecked = emptySet()
        },
        onCancel = onDismiss,
        onConfirm = {
            saveShortcuts(context, profile, draft.applyRemovals(unchecked))
            onDismiss()
        },
        bodyHeader = {
            ShortcutEditorHeader(
                draft, count,
                onMode = { modePicker = true },
                onAdd = {
                    replacing = null
                    if (draft.dormantFull) draft = draft.copy(mode = ShortcutMode.Mixed)
                    else choosing = true
                },
                onRestore = { restoring = true },
            )
        },
    )
}

private fun ShortcutConfig.editablePins(): List<HomeShortcut> =
    if (mode == ShortcutMode.Automatic) emptyList() else pins

@Composable
private fun HomeShortcut.editorToggle(
    known: Map<String, HomeShortcut>,
    owner: String?,
    parental: Boolean,
): ToggleItem {
    val title = currentPin(known, owner)?.title
    val label = if (title != null && allowedTitle(title, parental)) title.displayTitle().plainLabel
    else stringResource(R.string.common_unknown)
    return ToggleItem(
        id = key,
        iconRes = shortcutIcon(type),
        label = label,
        preferenceKey = HOME_SHORTCUTS_KEY,
        defaultValue = true,
    )
}

@Composable
private fun ShortcutEditorHeader(
    draft: ShortcutConfig,
    count: Int,
    onMode: () -> Unit,
    onAdd: () -> Unit,
    onRestore: () -> Unit,
) {
    ButtonRow(listOf(DialogButton(
        stringResource(R.string.home_shortcuts_mode_value, stringResource(draft.mode.label)),
        onMode,
    )))
    val hint = when (draft.mode) {
        ShortcutMode.Automatic -> R.string.home_shortcuts_auto_hint
        ShortcutMode.Manual -> R.string.home_shortcuts_manual_hint
        ShortcutMode.Mixed -> R.string.home_shortcuts_mixed_hint
    }
    BasicText(stringResource(hint), Modifier.padding(8.dp), style = typography().xs.copy(color = colorPalette().textSecondary))
    ButtonRow(listOf(DialogButton(
        if (draft.dormantFull) stringResource(R.string.home_shortcuts_edit)
        else stringResource(R.string.home_shortcuts_count, count, QUICK_ACCESS_SIZE),
        onAdd,
        enabled = count < QUICK_ACCESS_SIZE,
    )))
    if (draft.hidden.isNotEmpty()) {
        ButtonRow(listOf(DialogButton(
            stringResource(R.string.home_shortcuts_hidden, draft.hidden.size),
            onRestore,
        )))
    }
}

@Immutable
internal data class ShortcutOptions(
    val items: List<HomeShortcut>,
    val linkedPlaylistIds: Map<String, Long> = emptyMap(),
    val suggestedArtwork: Map<String, String> = emptyMap(),
    val parental: Boolean = false,
)

internal fun HomeActivityData.shortcutOptions(
    destinations: List<HomeShortcut>,
    suggestions: List<HomeShortcut>,
    pins: List<HomeShortcut>,
    parental: Boolean,
    online: Boolean = true,
): ShortcutOptions {
    val selected = pins.mapTo(mutableSetOf()) { it.key }
    val allowedSuggestions = if (online) {
        suggestions.filter { it.valid() && allowedTitle(it.title, parental) }
    } else emptyList()
    val history = homeShortcuts(this, emptyList(), online, parental)
    val items = (destinations + library + allowedSuggestions + pinnedSongs + history)
        .filter { it.valid() && allowedTitle(it.title, parental) && selected.add(it.key) }
    val artwork = buildMap<String, String> {
        allowedSuggestions.forEach { item ->
            item.artwork?.takeIf { it.isNotBlank() }?.let { putIfAbsent(item.key, it) }
        }
    }
    return ShortcutOptions(items, linkedPlaylistIds, artwork, parental)
}

internal fun ShortcutConfig.blockedRestores(
    known: Map<String, HomeShortcut>,
    selected: Set<String>,
): Set<String> {
    val valid = hiddenPinPositions.keys.filterTo(mutableSetOf()) { it in known }
    val full = pins.size + selected.count { it in valid } >= QUICK_ACCESS_SIZE
    return hiddenPinPositions.keys.filterTo(mutableSetOf()) { it !in valid || (full && it !in selected) }
}

@Composable
private fun RestoreShortcuts(
    profile: String,
    account: HomeAccountIdentity,
    hidden: List<String>,
    draft: ShortcutConfig,
    known: Map<String, HomeShortcut>,
    onRestore: (Set<String>, Map<String, HomeShortcut>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(profile, account, hidden) { mutableStateOf(emptySet<String>()) }
    val blocked = draft.blockedRestores(known, selected)
    val active = selected - blocked
    ToggleListDialog(
        frameTitle = stringResource(R.string.home_shortcuts_restore),
        items = hidden.mapIndexed { index, key ->
            val type = key.substringBefore(':')
            val category = shortcutCollections[type] ?: R.string.common_unknown
            val label = known[key]?.title?.displayTitle()?.plainLabel ?: stringResource(
                R.string.home_shortcuts_unavailable, stringResource(category), index + 1,
            )
            val reason = when {
                key !in blocked -> null
                key !in known -> stringResource(R.string.home_shortcuts_pin_unavailable)
                else -> stringResource(R.string.home_shortcuts_pin_full)
            }
            ToggleItem(key, shortcutIcon(type), label, HOME_SHORTCUTS_KEY, false, reason)
        },
        unavailableIds = blocked,
        checkedStatesOverride = hidden.map(active::contains),
        onCheckedChange = { index, checked ->
            val key = hidden[index]
            if (key !in blocked) selected = if (checked) active + key else active - key
        },
        onDismiss = onDismiss,
        onCancel = onDismiss,
        onConfirm = {
            onRestore(active, known)
            onDismiss()
        },
    )
}

@Composable
private fun rememberShortcutOptions(
    profile: String,
    destinations: List<HomeShortcut>,
    parental: Boolean,
    account: HomeAccountIdentity,
    draft: ShortcutConfig,
    selecting: Boolean,
): ShortcutOptions? {
    val context = LocalContext.current
    val paused by rememberPreference(pauseListenHistoryKey, false)
    val online by NetworkQualityHelper.isNetworkAvailableComposable(context)
    val lookup = if (selecting) ShortcutConfig() else ShortcutConfig(
        pins = draft.pins.filter { it.type == "track" || it.type == "episode" }.sortedBy { it.key },
    )
    return key(profile, parental, paused, online, account, selecting, lookup) {
        remember(context, destinations) {
            homeActivityFlow(context, true, paused, parental, lookup, selecting)
                .map {
                    val suggestions = if (account == currentHomeAccountIdentity()) suggestionsFor(profile) else emptyList()
                    it.shortcutOptions(destinations, suggestions, emptyList(), parental, online)
                }
                .catch { error ->
                    Timber.tag("HomeShortcuts").w("Cannot load choices: %s", error.javaClass.simpleName)
                    emit(HomeActivityData().shortcutOptions(destinations, emptyList(), emptyList(), parental))
                }
        }.collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA).value
    }
}

@Composable
private fun ShortcutChoices(
    choices: ShortcutOptions?,
    pins: List<HomeShortcut>,
    title: String,
    onChoose: (HomeShortcut) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf(TextFieldValue()) }
    val labels = shortcutCollections.mapValues { stringResource(it.value) }
    val visible = remember(choices, pins, query.text, labels) {
        val filter = query.text.trim()
        choices?.items.orEmpty().filter {
            val matches = it.title.displayTitle().text.contains(filter, true) || labels[it.type]?.contains(filter, true) == true
            matches && pins.none { pin -> pin.key == it.key }
        }
    }
    DialogFrame(
        title = title,
        onDismiss = onDismiss,
        bodyPadding = PaddingValues(horizontal = 16.dp),
        footer = {
            ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_cancel), onDismiss, danger = true)))
        },
    ) {
        UnifiedSearchBar(
            input = query,
            onInputChanged = { query = it },
            placeholderRes = R.string.search_title,
            baseSurface = colorPalette().background0,
            onClear = { query = TextFieldValue() },
            modifier = Modifier.fillMaxWidth(),
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f, false)) {
            if (choices != null && visible.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    BasicText(stringResource(R.string.search_no_results_message), style = typography().s.copy(color = colorPalette().text))
                }
            }
            items(visible, key = { it.key }, contentType = { "choice" }) { item ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(uiRoundnessShape())
                        .clickable { onChoose(item) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ShortcutCover(item, item.coverShape(), options = choices)
                    Column {
                        val name = remember(item.title) { item.title.displayTitle() }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (name.explicit) ExplicitBadge(
                                colorPalette().accent, Modifier.padding(end = 4.dp).size(18.dp),
                                passive = true,
                            )
                            BasicText(name.text, style = typography().xs.semiBold.copy(color = colorPalette().text),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        labels[item.type]?.let {
                            BasicText(it, style = typography().xs.copy(color = colorPalette().textSecondary))
                        }
                    }
                }
            }
        }
    }
}
