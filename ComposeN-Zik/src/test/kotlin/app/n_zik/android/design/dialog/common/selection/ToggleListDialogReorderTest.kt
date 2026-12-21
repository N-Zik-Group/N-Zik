package app.n_zik.android.design.dialog.common.selection

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class ToggleListDialogReorderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `reorder menu moves a locked toggle past an unavailable row and preserves the pinned prefix`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val order = mutableStateOf(listOf("Pinned", "First", "Unavailable", "Last"))
        val moves = mutableListOf<Pair<String, String>>()
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape,
            uiRoundnessShape = CircleShape,
            artistThumbnailShape = CircleShape,
        )
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                ToggleListDialog(
                    items = order.value.map { id -> ToggleItem(id, R.drawable.reorder, id, id, false) },
                    checkedStatesOverride = List(order.value.size) { false },
                    pinnedItemCount = 1,
                    lockedCheckedIds = setOf("First"),
                    unavailableIds = setOf("Unavailable"),
                    onMove = { from, to ->
                        moves.add(from to to)
                        val next = order.value.toMutableList()
                        val target = next.indexOf(to)
                        next.add(target, next.removeAt(next.indexOf(from)))
                        order.value = next
                    },
                )
            }
        }

        fun handleLabel(row: String) = app.getString(R.string.common_reorder_item_button, row)
        val moveUp = app.getString(R.string.common_reorder_move_up)
        val moveDown = app.getString(R.string.common_reorder_move_down)

        compose.onNodeWithContentDescription(handleLabel("Pinned")).assertDoesNotExist()
        compose.onNodeWithContentDescription(handleLabel("Unavailable")).assertDoesNotExist()
        compose.onNodeWithContentDescription(handleLabel("First")).assertHasClickAction().performClick()
        compose.onNodeWithText(moveUp).assertDoesNotExist()
        compose.onNodeWithText(moveDown).performClick()

        compose.runOnIdle {
            assertEquals(listOf("First" to "Last"), moves)
            assertEquals(listOf("Pinned", "Unavailable", "Last", "First"), order.value)
        }

        compose.onNodeWithContentDescription(handleLabel("First")).performClick()
        compose.onNodeWithText(moveDown).assertDoesNotExist()
        compose.onNodeWithText(moveUp).performClick()

        compose.runOnIdle {
            assertEquals(listOf("First" to "Last", "First" to "Last"), moves)
            assertEquals(listOf("Pinned", "Unavailable", "First", "Last"), order.value)
        }
    }
}
