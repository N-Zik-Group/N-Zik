package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogFrame
import app.n_zik.android.components.dialog.common.ToggleItem
import app.n_zik.android.components.dialog.common.ToggleListDialog
import app.n_zik.android.components.dialog.common.ValueSelectorDialog
import app.n_zik.android.components.search.UnifiedSearchBar
import app.n_zik.android.typography
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.semiBold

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
    var modePicker by remember(profile) { mutableStateOf(false) }
    var replacing by remember(profile) { mutableStateOf(replace) }
    var choosing by remember(profile) { mutableStateOf(replace != null) }
    val destinations = remember(context) { context.builtInShortcuts() }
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
            profile, destinations, draft.pins, parental,
            title = stringResource(if (replacing == null) R.string.home_shortcuts_add else R.string.recommendations_replace_shortcut),
            onChoose = {
                draft = draft.applyRemovals(unchecked).pin(it, replacing)
                unchecked = emptySet()
                choosing = false
            },
            onDismiss = { choosing = false },
        )
        return
    }
    val pins = if (draft.mode == ShortcutMode.Automatic) emptyList() else draft.pins
    val count = draft.pins.count { it.key !in unchecked }
    ToggleListDialog(
        frameTitle = stringResource(R.string.recommendations_quick_access),
        items = pins.map { item ->
            val label = destinations.firstOrNull { it.type == item.type }?.title ?: item.title
            ToggleItem(
                id = item.key,
                iconRes = shortcutIcon(item.type),
                label = if (allowedTitle(label, parental)) label else stringResource(R.string.common_unknown),
                preferenceKey = HOME_SHORTCUTS_KEY,
                defaultValue = true,
            )
        },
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
            ButtonRow(listOf(DialogButton(
                stringResource(R.string.home_shortcuts_mode_value, stringResource(draft.mode.label)),
                { modePicker = true },
            )))
            val hint = when (draft.mode) {
                ShortcutMode.Automatic -> R.string.home_shortcuts_auto_hint
                ShortcutMode.Manual -> R.string.home_shortcuts_manual_hint
                ShortcutMode.Mixed -> R.string.home_shortcuts_mixed_hint
            }
            BasicText(stringResource(hint), Modifier.padding(8.dp), style = typography().xs.copy(color = colorPalette().textSecondary))
            ButtonRow(listOf(DialogButton(
                stringResource(R.string.home_shortcuts_count, count, QUICK_ACCESS_SIZE),
                {
                    replacing = null
                    choosing = true
                },
                enabled = count < QUICK_ACCESS_SIZE,
            )))
        },
    )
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
): ShortcutOptions {
    val selected = pins.mapTo(mutableSetOf()) { it.key }
    val allowedSuggestions = suggestions.filter { it.valid() && allowedTitle(it.title, parental) }
    val items = (destinations + library + allowedSuggestions + pinnedSongs)
        .filter { it.valid() && allowedTitle(it.title, parental) && selected.add(it.key) }
    val artwork = buildMap<String, String> {
        allowedSuggestions.forEach { item ->
            item.artwork?.takeIf { it.isNotBlank() }?.let { putIfAbsent(item.key, it) }
        }
    }
    return ShortcutOptions(items, linkedPlaylistIds, artwork, parental)
}

@Composable
private fun ShortcutChoices(
    profile: String,
    destinations: List<HomeShortcut>,
    pins: List<HomeShortcut>,
    parental: Boolean,
    title: String,
    onChoose: (HomeShortcut) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf(TextFieldValue()) }
    val choices by key(profile, parental, pins) {
        remember(context, destinations) {
            homeActivityFlow(context, true, true, parental, ShortcutConfig(), selecting = true)
                .map { it.shortcutOptions(destinations, suggestionsFor(profile), pins, parental) }
                .catch { error ->
                    Timber.tag("HomeShortcuts").w("Cannot load choices: %s", error.javaClass.simpleName)
                    emit(HomeActivityData().shortcutOptions(destinations, emptyList(), pins, parental))
                }
        }.collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
    }
    val labels = shortcutCollections.mapValues { stringResource(it.value) }
    val visible = remember(choices, query.text, labels) {
        val filter = query.text.trim()
        choices?.items.orEmpty().filter {
            it.title.contains(filter, true) || labels[it.type]?.contains(filter, true) == true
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
                        BasicText(item.title, style = typography().xs.semiBold.copy(color = colorPalette().text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        labels[item.type]?.let {
                            BasicText(it, style = typography().xs.copy(color = colorPalette().textSecondary))
                        }
                    }
                }
            }
        }
    }
}
