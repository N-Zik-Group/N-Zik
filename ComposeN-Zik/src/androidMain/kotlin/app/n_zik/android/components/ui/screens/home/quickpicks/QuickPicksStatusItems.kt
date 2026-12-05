package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.MainApplication
import app.n_zik.android.R
import app.n_zik.android.components.OfflineContent
import app.n_zik.android.typography
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.center
import app.n_zik.android.utils.secondary

internal fun LazyListScope.quickPicksStatusItems(
    isOnline: Boolean,
    state: HomeQuickPicksState,
    currentYouTubeLoggedIn: Boolean,
    refresh: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    if (!isOnline) {
        item(key = "offline_content") {
            Spacer(modifier = Modifier.height(50.dp))
            OfflineContent(modifier = Modifier.fillMaxWidth())
        }
    } else if (state.relatedPageResult.value?.exceptionOrNull() != null ||
        (state.homePageInit.value == null && state.homePageResult.value?.isFailure == true)
    ) {
        item(key = "error_related") {
            Spacer(modifier = Modifier.height(50.dp))
            BasicText(text = stringResource(R.string.recommendations_load_failed_message), style = typography().s.secondary.center, modifier = Modifier.fillMaxWidth().padding(all = 16.dp).clickable(onClick = refresh))
        }
    } else {
        if (!currentYouTubeLoggedIn) {
            item(key = "login_prompt") {
                Spacer(modifier = Modifier.height(50.dp))
                BasicText(text = stringResource(R.string.home_youtube_login_description), style = typography().s.secondary.center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable(onClick = onSettingsClick))
            }
        } else if (MainApplication.cookieStatus in listOf(MainApplication.CookieStatus.INVALID, MainApplication.CookieStatus.EXPIRED)) {
            item(key = "cookie_error") {
                Spacer(modifier = Modifier.height(50.dp))
                BasicText(text = stringResource(R.string.account_youtube_cookie_invalid), style = typography().s.secondary.center, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clickable(onClick = onSettingsClick))
            }
        }
    }
    item(key = "bottom_spacer") {
        Spacer(modifier = Modifier.height(Dimensions.bottomSpacer))
    }
}
