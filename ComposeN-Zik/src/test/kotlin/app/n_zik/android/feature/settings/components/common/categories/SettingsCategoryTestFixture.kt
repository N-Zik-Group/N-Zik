package app.n_zik.android.feature.settings.components.common.categories

import java.time.Duration

import android.content.Context
import android.os.Looper
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.robolectric.Shadows

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.profiles.preferences.setActiveProfile
internal fun settingsCategoryTestAppearance() = Appearance(
    colorPalette = DefaultDarkColorPalette,
    typography = typographyOf(Color.White, true, false, FontType.Rubik),
    thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
)

internal fun resetSettingsCategoryTestPreferences(context: Context) {
    setActiveProfile("default", context)
    context.preferences.edit().clear().putString("organization-test-sentinel", "unchanged").commit()
    val application = mockk<MainApplication>()
    every { application.applicationContext } returns context
    Dependencies.init(application)
}

internal fun pumpSettingsCategoryUntil(composeRule: ComposeContentTestRule, label: String, condition: () -> Boolean) {
    val deadline = System.currentTimeMillis() + 30_000
    while (System.currentTimeMillis() < deadline) {
        composeRule.mainClock.advanceTimeBy(250)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
        if (condition()) return
    }
    assertTrue(label, condition())
}

internal fun settleSettingsCategorySearch(composeRule: ComposeContentTestRule) {
    composeRule.mainClock.advanceTimeBy(500)
    Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
}
