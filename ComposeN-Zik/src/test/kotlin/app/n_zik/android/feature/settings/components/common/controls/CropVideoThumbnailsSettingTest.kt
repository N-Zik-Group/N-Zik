package app.n_zik.android.feature.settings.components.common.controls

import androidx.compose.foundation.layout.WindowInsets

import app.n_zik.android.LocalPlayerAwareWindowInsets

import android.app.Application

import android.content.Context

import androidx.compose.animation.ExperimentalAnimationApi

import androidx.compose.foundation.shape.CircleShape

import androidx.compose.runtime.CompositionLocalProvider

import androidx.compose.ui.graphics.Color

import androidx.compose.ui.test.junit4.createComposeRule

import androidx.compose.ui.test.onNodeWithText

import androidx.navigation.compose.rememberNavController

import androidx.test.core.app.ApplicationProvider

import app.n_zik.android.design.theme.options.FontType

import app.n_zik.android.feature.settings.components.appearance.AppearanceSettings
import app.n_zik.android.design.styling.Appearance

import app.n_zik.android.design.styling.DefaultDarkColorPalette

import app.n_zik.android.design.styling.LocalAppearance

import app.n_zik.android.design.styling.typographyOf

import app.n_zik.android.data.settings.playerTypeKey

import app.n_zik.android.R

import org.junit.Rule

import org.junit.Test

import org.junit.runner.RunWith

import org.robolectric.RobolectricTestRunner

import org.robolectric.annotation.Config



/**

 * Compose UI tests for the "Crop video thumbnails" row in [AppearanceSettings].

 *

 * The row must be visible for BOTH player types (Essential and Modern) — it used to be

 * rendered only inside the `playerType == PlayerType.Essential` block, while the setting

 * itself (`cropVideoThumbnails`) is applied by `Thumbnail.kt` regardless of the player

 * type, leaving Modern users with an applied setting they could not change.

 *

 * JUnit 4 + [RobolectricTestRunner], executed through the project's junit-vintage-engine

 * on the JUnit 5 platform (the `createComposeRule()` rule only works with JUnit 4),

 * with the plain [Application] so the app's heavy init (DI, Room, player) is skipped.

 */

@RunWith(RobolectricTestRunner::class)

@Config(sdk = [33], application = Application::class)

@OptIn(ExperimentalAnimationApi::class)

class CropVideoThumbnailsSettingTest {



    @get:Rule

    val composeRule = createComposeRule()



    private val context: Context = ApplicationProvider.getApplicationContext()

    private val cropLabel: String = context.getString(R.string.settings_player_crop_video_artwork_label)



    private val appearance = Appearance(

        colorPalette = DefaultDarkColorPalette,

        typography = typographyOf(Color.White, true, false, FontType.Rubik),

        thumbnailShape = CircleShape,

        uiRoundnessShape = CircleShape,

        artistThumbnailShape = CircleShape,

    )



    /** The app reads `playerType` from the per-profile preferences file; with the default profile (`getActiveProfile` → "default") the file name is "preferences" and the enum is stored as its name (see `putEnum`). */
    private fun setPlayerType(value: String) {

        context.getSharedPreferences("preferences", Context.MODE_PRIVATE)

            .edit()

            .putString(playerTypeKey, value)

            .apply()

    }



    private fun appearanceSettings(playerType: String) {

        setPlayerType(playerType)

        composeRule.setContent {

            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {

                AppearanceSettings(navController = rememberNavController())

            }

        }

    }



    // `assertExists` (not `assertIsDisplayed`): the row is deep in the settings screen,

    // outside the Robolectric test viewport, so visibility cannot be asserted — but the


    // behavior under test is composition itself: before the fix the row was only

    // composed for the Essential player, so a missing node is exactly the failure mode.

    @Test

    fun cropVideoThumbnailsRowIsComposedWhenPlayerTypeIsModern() {

        appearanceSettings("Modern")



        composeRule.onNodeWithText(cropLabel).assertExists()

    }



    @Test

    fun cropVideoThumbnailsRowIsComposedWhenPlayerTypeIsEssential() {

        appearanceSettings("Essential")



        composeRule.onNodeWithText(cropLabel).assertExists()

    }

}
