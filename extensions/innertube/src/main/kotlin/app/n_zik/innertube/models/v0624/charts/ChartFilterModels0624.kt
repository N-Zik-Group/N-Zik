package app.n_zik.innertube.models.v0624.charts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Subheader (
    val musicSideAlignedItemRenderer: MusicSideAlignedItemRenderer? = null
)

@Serializable
data class MusicSideAlignedItemRenderer (
    val startItems: List<StartItem>? = null,
    val trackingParams: String? = null
)

@Serializable
data class StartItem (
    val musicSortFilterButtonRenderer: MusicSortFilterButtonRenderer? = null
)

@Serializable
data class MusicSortFilterButtonRenderer (
    val title: TextClass? = null,
    //val icon: Icon? = null,
    val menu: MusicSortFilterButtonRendererMenu? = null,
    val accessibility: AccessibilityData? = null,
    val trackingParams: String? = null
)

@Serializable
data class MusicSortFilterButtonRendererMenu (
    val musicMultiSelectMenuRenderer: MusicMultiSelectMenuRenderer? = null
)

@Serializable
data class MusicMultiSelectMenuRenderer (
    val title: MusicMultiSelectMenuRendererTitle? = null,
    val options: List<Option>? = null,
    val trackingParams: String? = null,
    val formEntityKey: ID? = null
)

@Serializable
enum class ID(val value: String) {
    @SerialName("EiVleHBsb3JlX2NoYXJ0c19jb3VudHJ5X21lbnVfMzE2NzY2NTY3IJABKAE%3D") EiVleHBsb3JlX2NoYXJ0C19Jb3VudHJ5X21LbnVfMzE2NzY2NTY3IJABKAE3D("EiVleHBsb3JlX2NoYXJ0c19jb3VudHJ5X21lbnVfMzE2NzY2NTY3IJABKAE%3D");
}

@Serializable
data class Option (
    val musicMultiSelectMenuItemRenderer: MusicMultiSelectMenuItemRenderer? = null,
    val musicMenuItemDividerRenderer: MusicMenuItemDividerRenderer? = null
)

@Serializable
data class MusicMultiSelectMenuItemRenderer (
    val title: TextClass? = null,
    val formItemEntityKey: String? = null,
    val trackingParams: String? = null,
    //val selectedIcon: Icon? = null,
    val selectedAccessibility: AccessibilityData? = null,
    val deselectedAccessibility: AccessibilityData? = null,
    val selectedCommand: SelectedCommand? = null
)

@Serializable
data class SelectedCommand (
    val clickTrackingParams: String? = null,
    val commandExecutorCommand: CommandExecutorCommand? = null
)

@Serializable
data class CommandExecutorCommand (
    val commands: List<CommandExecutorCommandCommand>? = null
)

@Serializable
data class CommandExecutorCommandCommand (
    val clickTrackingParams: String? = null,
    val musicCheckboxFormItemMutatedCommand: MusicCheckboxFormItemMutatedCommand? = null,
    val musicBrowseFormBinderCommand: MusicBrowseFormBinderCommand? = null
)

@Serializable
data class MusicBrowseFormBinderCommand (
    val browseEndpoint: MusicBrowseFormBinderCommandBrowseEndpoint? = null,
    val formEntityKey: ID? = null
)

@Serializable
data class MusicBrowseFormBinderCommandBrowseEndpoint (
    @SerialName("browseId")
    val browseID: BrowseID? = null,

    val navigationType: NavigationType? = null
)

@Serializable
enum class BrowseID(val value: String) {
    @SerialName("FEmusic_charts") FEmusicCharts("FEmusic_charts");
}

@Serializable
enum class NavigationType(val value: String) {
    @SerialName("BROWSE_NAVIGATION_TYPE_LOAD_IN_PLACE") BrowseNavigationTypeLoadInPlace("BROWSE_NAVIGATION_TYPE_LOAD_IN_PLACE");
}

@Serializable
data class MusicCheckboxFormItemMutatedCommand (
    val formItemEntityKey: String? = null,
    val newCheckedState: Boolean? = null
)

@Serializable
data class MusicMultiSelectMenuRendererTitle (
    val musicMenuTitleRenderer: MusicMenuTitleRenderer? = null
)

@Serializable
data class MusicMenuTitleRenderer (
    val primaryText: TextClass? = null
)

@Serializable
data class FrameworkUpdates (
    val entityBatchUpdate: EntityBatchUpdate? = null
)

@Serializable
data class EntityBatchUpdate (
    val mutations: List<Mutation>? = null,
    val timestamp: Timestamp? = null
)

@Serializable
data class Mutation (
    val entityKey: String? = null,
    val type: Type? = null,
    val payload: Payload? = null
)

@Serializable
data class Payload (
    val musicForm: MusicForm? = null,
    val musicFormBooleanChoice: MusicFormBooleanChoice? = null
)

@Serializable
data class MusicForm (
    val id: ID? = null,
    val booleanChoiceEntityKeys: List<String>? = null
)

@Serializable
data class MusicFormBooleanChoice (
    val id: String? = null,
    val parentFormEntityKey: ID? = null,
    val selected: Boolean? = null,
    val opaqueToken: String? = null
)

@Serializable
enum class Type(val value: String) {
    @SerialName("ENTITY_MUTATION_TYPE_REPLACE") EntityMutationTypeReplace("ENTITY_MUTATION_TYPE_REPLACE");
}

@Serializable
data class Timestamp (
    val seconds: String? = null,
    val nanos: Long? = null
)
