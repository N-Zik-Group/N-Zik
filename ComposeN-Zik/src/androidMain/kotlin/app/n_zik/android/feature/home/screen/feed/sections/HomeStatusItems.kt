package app.n_zik.android.feature.home.screen.feed.sections

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.loading.OfflineContent
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.center
import app.n_zik.android.design.styling.secondary
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.home.screen.feed.state.HomeFeedState

internal fun LazyListScope.homeStatusItems(
    isOnline: Boolean,
    state: HomeFeedState,
    currentYouTubeLoggedIn: Boolean,
    refresh: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    if (!isOnline) {
        item(key = "offline_content") {
            Spacer(modifier = Modifier.height(50.dp))
            OfflineContent(modifier = Modifier.fillMaxWidth())
        }
    } else if (state.hasVisibleLoadFailure()) {
        item(key = "error_related") {
            Spacer(modifier = Modifier.height(50.dp))
            HomeStatusMessage(stringResource(R.string.recommendations_load_failed_message), 16.dp, refresh)
        }
    } else {
        if (!currentYouTubeLoggedIn) {
            item(key = "login_prompt") {
                Spacer(modifier = Modifier.height(50.dp))
                HomeStatusMessage(stringResource(R.string.home_youtube_login_description), 8.dp, onSettingsClick)
            }
        } else if (MainApplication.cookieStatus in listOf(MainApplication.CookieStatus.INVALID, MainApplication.CookieStatus.EXPIRED)) {
            item(key = "cookie_error") {
                Spacer(modifier = Modifier.height(50.dp))
                HomeStatusMessage(stringResource(R.string.account_youtube_cookie_invalid), 8.dp, onSettingsClick)
            }
        }
    }
    item(key = "bottom_spacer") {
        Spacer(modifier = Modifier.height(Dimensions.bottomSpacer))
    }
}

@Composable
private fun HomeStatusMessage(text: String, verticalPadding: Dp, onClick: () -> Unit) {
    BasicText(
        text = text,
        style = typography().s.secondary.center,
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = verticalPadding)
            .clickable(
                interactionSource = null,
                indication = shapedPressIndication(uiRoundnessShape()),
                onClick = onClick,
            ),
    )
}
