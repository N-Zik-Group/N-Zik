package app.n_zik.android.feature.onboarding.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule

import app.n_zik.android.R
import app.n_zik.android.data.profiles.preferences.profileSecurePrefs
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.integration.lastfm.lastfmSessionKey

internal abstract class OnboardingProfileScreenWiringTestBase {
    @get:Rule
    val composeRule = createComposeRule()

    protected val context: Context = ApplicationProvider.getApplicationContext()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    protected var completed = false

    @Before
    fun setUp() {
        completed = false
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    /** Stubs the keystore-backed secure prefs: [cookie] under [ytCookieKey], everything else empty. */
    protected fun mockSecurePrefs(cookie: String) {
        val secure = mockk<SharedPreferences>()
        every { secure.getString(ytCookieKey, "") } returns cookie
        every { secure.getString(discordPersonalAccessTokenKey, "") } returns ""
        every { secure.getString(lastfmSessionKey, "") } returns ""
        mockkStatic("app.n_zik.android.data.profiles.preferences.ProfileSecurePrefsKt")
        every { profileSecurePrefs(any(), "default") } returns secure
    }

    protected fun showScreen(settings: GlassSettings? = null, fontScale: Float? = null) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalGlassPreviewSettings provides settings,
                LocalDensity provides Density(LocalDensity.current.density, fontScale ?: LocalDensity.current.fontScale),
            ) {
                OnboardingProfileScreen(onComplete = { completed = true })
            }
        }
    }

    /** Waits for the one-shot account state load to settle: [lockedCount] "Not logged in" badges. */
    protected fun waitForLockState(lockedCount: Int) {
        val locked = context.getString(R.string.profile_identity_source_not_connected)
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            if (runCatching { composeRule.onAllNodesWithText(locked).fetchSemanticsNodes().size == lockedCount }.getOrDefault(false)) return
            Thread.sleep(50)
            composeRule.waitForIdle()
        }
        fail("The account lock state never settled to $lockedCount locked badge(s) within 10 s")
    }

    protected val profileStore: SharedPreferences
        get() = context.getSharedPreferences("profile_preferences", Context.MODE_PRIVATE)

    protected val plainPrefs: SharedPreferences
        get() = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)

    protected val legacyStore: SharedPreferences
        get() = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
}
