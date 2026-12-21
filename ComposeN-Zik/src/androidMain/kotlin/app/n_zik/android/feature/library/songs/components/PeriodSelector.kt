package app.n_zik.android.feature.library.songs.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.json.JSONArray
import app.n_zik.android.R
import app.n_zik.android.design.menu.entries.SelectionMenu
import app.n_zik.android.design.menu.sort.visibleSortMenuOptions
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.library.options.StatisticsType
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.rememberPreference

class PeriodSelector private constructor(
    override val menuState: MenuState,
    periodState: MutableState<StatisticsType>,
    styleState: MutableState<MenuStyle>,
    private val sortMenuOrderKey: String? = null,
    private val sortMenuPrefix: String? = null
): MenuIcon, Descriptive, Menu {

    companion object {
        @Composable
        operator fun invoke(
            prefKey: Preference.Key<StatisticsType>,
            sortMenuOrderKey: String? = null,
            sortMenuPrefix: String? = null
        ): PeriodSelector =
            PeriodSelector(
                LocalMenuState.current,
                Preference.remember( prefKey ),
                rememberPreference( menuStyleKey, MenuStyle.List ),
                sortMenuOrderKey,
                sortMenuPrefix
            )
    }

    var period: StatisticsType by periodState

    override val iconId: Int = period.iconId
    override val messageId: Int = R.string.statistics_title
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override var menuStyle: MenuStyle by styleState

    fun onDismiss( period: StatisticsType ) {
        this.period = period
        menuState.hide()
    }

    override fun onShortClick() = openMenu()

    @Composable
    override fun ListMenu() = PeriodMenu(MenuStyle.List)

    @Composable
    override fun GridMenu() = PeriodMenu(MenuStyle.Grid)

    @Composable
    private fun readSortedEntries(): List<StatisticsType> {
        if (sortMenuOrderKey == null || sortMenuPrefix == null) {
            return StatisticsType.entries
        }
        val savedOrderJson = rememberPreference(sortMenuOrderKey, "").value
        val allEntries = StatisticsType.entries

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

        val enumMap = remember(allEntries) { allEntries.associateBy { it.name } }
        val availableIds = enumMap.keys.toList()
        val visibleIds = availableIds.filter { id ->
            rememberPreference("${sortMenuPrefix}_sort_${id}_visible", true).value
        }.toSet()
        return visibleSortMenuOptions(enumMap, availableIds, savedIds.orEmpty(), visibleIds, period.name)
    }

    @Composable
    override fun MenuComponent() = PeriodMenu(menuStyle)

    @Composable
    private fun PeriodMenu(style: MenuStyle) {
        val size by rememberPreference( MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10` )
        val sizeCustomValue by rememberPreference( MaxTopPlaylistItemsCustomValueKey, 10 )
        val sizeLabel = when (size) {
            MaxTopPlaylistItems.Unlimited -> stringResource(R.string.statistics_items_limit_unlimited)
            else -> size.toInt(sizeCustomValue).toString()
        }
        SelectionMenu(
            title = stringResource(R.string.statistics_top_period_title, sizeLabel),
            choices = readSortedEntries(),
            selectedChoice = period,
            label = { it.text },
            icon = { it.iconId },
            style = style,
            onSelected = ::onDismiss,
        )
    }
}
