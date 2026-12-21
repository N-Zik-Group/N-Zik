package app.n_zik.android.components.menu.sort

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import app.n_zik.android.R
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.entries.menuChoiceClick
import app.n_zik.android.components.menu.entries.menuSelectionSemantics
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.navigation.header.TabToolBar
import app.n_zik.android.components.tab.toolbar.Clickable
import app.n_zik.android.components.tab.toolbar.Menu
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.components.ui.icons.iconBadgeBackground
import app.n_zik.android.core.resources.TextView
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.core.resources.Drawable
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.core.settings.Preference
import app.n_zik.android.core.settings.menuStyleKey
import app.n_zik.android.core.settings.rememberPreference

internal fun <T : Any> visibleSortMenuOptions(
    options: Map<String, T>,
    availableIds: List<String>,
    savedOrder: List<String>,
    visibleIds: Set<String>,
    activeId: String,
): List<T> = (savedOrder + availableIds + activeId).distinct().mapNotNull { id ->
    options[id].takeIf { id == activeId || id in visibleIds }
}.ifEmpty { listOfNotNull(availableIds.firstNotNullOfOrNull(options::get)) }

open class Sort<T> (
    override val menuState: MenuState,
    private val sortByState: MutableState<T>,
    sortOrderState: MutableState<SortOrder>,
    styleState: MutableState<MenuStyle>,
    private val sortMenuOrderKey: String? = null,
    private val sortMenuPrefix: String? = null,
    private val optionIds: List<String>? = null,
    private val optionId: (T) -> String = { it.name },
): MenuIcon, Clickable, Menu where T : Enum<T>, T : TextView {

    companion object {
        @Composable
        inline operator fun<reified T> invoke(
            sortByPrefKey: Preference.Key<T>,
            sortOrderPrefKey: Preference.Key<SortOrder>,
            sortMenuOrderKey: String? = null,
            sortMenuPrefix: String? = null,
            optionIds: List<String>? = null,
            noinline optionId: (T) -> String = { it.name },
        ): Sort<T> where T : Enum<T>, T : TextView = Sort(
            LocalMenuState.current,
            Preference.remember( sortByPrefKey ),
            Preference.remember( sortOrderPrefKey ),
            rememberPreference( menuStyleKey, MenuStyle.List ),
            sortMenuOrderKey,
            sortMenuPrefix,
            optionIds,
            optionId,
        )
    }

    open val arrowDirection: State<Float>
        @Composable
        get() = animateFloatAsState(
            targetValue = sortOrder.rotationZ,
            animationSpec = tween(durationMillis = 400, easing = LinearEasing),
            label = ""
        )
    override val iconId: Int = R.drawable.arrow_up
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.library_sort_order_title )

    var onDeviceCriterionAvailable = false

    open var sortBy: T
        get() = sortByState.value.let { saved ->
            val allowed = getEnumConstants()
            saved.takeIf(allowed::contains) ?: allowed.firstOrNull() ?: saved
        }
        set(value) { sortByState.value = value }
    open var sortOrder: SortOrder by sortOrderState
    override var menuStyle: MenuStyle by styleState

    override fun onShortClick() {
        sortOrder = !sortOrder
        Toaster.s(if (sortOrder == SortOrder.Ascending) R.string.library_sorted_ascending else R.string.library_sorted_descending)
    }
    override fun onLongClick() = openMenu()
    override val menuLongClick: (() -> Unit) get() = ::onLongClick
    override val menuLongClickLabel: String
        @Composable
        get() = stringResource(R.string.library_sort_action_choose_criterion)

    @Suppress("UNCHECKED_CAST")
    protected open fun getEnumConstants(): List<T> {
        return (sortByState.value.declaringJavaClass.enumConstants as? Array<T>)?.toList().orEmpty()
            .filter { onDeviceCriterionAvailable || it.name != "OnDevice" }
    }

    @Composable
    private fun readSortedEnumConstants(): List<T> {
        if (sortMenuOrderKey == null || sortMenuPrefix == null) {
            return getEnumConstants()
        }
        val savedOrderJson = rememberPreference(sortMenuOrderKey, "").value
        val constantsById = getEnumConstants().associateBy(optionId)
        val availableIds = optionIds ?: constantsById.keys.toList()

        val savedIds = remember(savedOrderJson) {
            if (savedOrderJson.isBlank()) null
            else try {
                val a = JSONArray(savedOrderJson)
                val ids = mutableListOf<String>()
                val seen = mutableSetOf<String>()
                for (i in 0 until a.length()) {
                    val id = a.getString(i)
                    if (seen.add(id)) ids.add(id)
                }
                ids
            } catch (_: Exception) { null }
        }

        val visibleIds = availableIds.filter { id ->
            rememberPreference("${sortMenuPrefix}_sort_${id}_visible", true).value
        }.toSet()
        return visibleSortMenuOptions(constantsById, availableIds, savedIds.orEmpty(), visibleIds, optionId(sortBy))
    }

    @Composable
    override fun ListMenu() {
        val sortedConstants = readSortedEnumConstants()
        ListMenu.Menu(title = menuIconTitle) {
            sortedConstants.forEach {
                val isSelected = it == sortBy
                ListMenu.Entry(
                    text = it.text,
                    icon = {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .iconBadgeBackground(
                                    color = if (isSelected) colorPalette().accent.copy(alpha = 0.2f) else colorPalette().accent.copy(alpha = 0.1f),
                                    shape = uiRoundnessShape()
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter =
                                    if( it is Drawable )
                                        it.icon
                                    else
                                        painterResource( R.drawable.close ),
                                contentDescription = null,
                                tint = colorPalette().accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    modifier = menuSelectionSemantics(isSelected).then(
                        if (isSelected) Modifier.background(colorPalette().accent.copy(alpha = 0.1f), uiRoundnessShape()) else Modifier,
                    ),
                    trailingContent = {
                        AnimatedVisibility(
                            visible = isSelected,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut()
                        ) {
                            RadioButton(
                                selected = true,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colorPalette().accent,
                                    unselectedColor = colorPalette().textSecondary
                                )
                            )
                        }
                    },
                    onClick = menuChoiceClick(menuIconTitle, it.text, isSelected) {
                        menuState.hide()
                        sortBy = it
                    }
                )
            }
        }
    }

    @Composable
    override fun GridMenu() {
        val sortedConstants = readSortedEnumConstants()
        GridMenu.Menu(title = menuIconTitle) {
            items(
                items = sortedConstants,
                key = Enum<T>::ordinal
            ) {
                val isSelected = it == sortBy
                GridMenu.Entry(
                    text = it.text,
                    modifier = menuSelectionSemantics(isSelected).then(
                        if (isSelected) Modifier.background(colorPalette().accent.copy(alpha = 0.1f), uiRoundnessShape()) else Modifier,
                    ),
                    iconHasOwnBackground = true,
                    icon = {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .iconBadgeBackground(
                                    color = if (isSelected) colorPalette().accent.copy(alpha = 0.2f) else colorPalette().accent.copy(alpha = 0.1f),
                                    shape = uiRoundnessShape()
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter =
                                    if( it is Drawable )
                                        it.icon
                                    else
                                        painterResource( R.drawable.close ),
                                contentDescription = null,
                                tint = colorPalette().accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    trailingContent = {
                        AnimatedVisibility(
                            visible = isSelected,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut()
                        ) {
                            RadioButton(
                                selected = true,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = colorPalette().accent,
                                    unselectedColor = colorPalette().textSecondary
                                )
                            )
                        }
                    },
                    onClick = menuChoiceClick(menuIconTitle, it.text, isSelected) {
                        menuState.hide()
                        sortBy = it
                    }
                )
            }
        }
    }

    @Composable
    override fun MenuComponent() {
        if( menuStyle == MenuStyle.List )
            ListMenu()
        else
            GridMenu()
    }

    @Composable
    override fun ToolBarButton() {
        val animatedArrow by arrowDirection
        val label = menuIconTitle
        val longClickLabel = menuLongClickLabel

        TabToolBar.Icon(
            icon,
            color,
            sizeDp,
            isEnabled,
            this.modifier.graphicsLayer { rotationZ = animatedArrow },
            this::onShortClick,
            this::onLongClick,
            contentDescription = label,
            onLongClickLabel = longClickLabel,
        )
    }
}
