package app.n_zik.android.feature.rewind.screen

import app.n_zik.android.design.state.saveable.TolerantEnumStateSaver

import java.time.Month
import java.time.Year
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.rememberDataStoreBooleanPreference
import app.n_zik.android.feature.rewind.screen.data.MonthlyStat
import app.n_zik.android.feature.rewind.screen.data.RewindHomeGlobal
import app.n_zik.android.feature.rewind.screen.data.RewindHomeYear
import app.n_zik.android.feature.rewind.screen.data.TopArtworks
import app.n_zik.android.feature.rewind.screen.home.RewindHomeContent

/** Opens listening recaps once their periods have finished and handles unavailable-period taps. */
@Composable
fun RewindHomeScreen(
    navController: NavController,
    miniPlayer: @Composable () -> Unit = {}
) {
    val palette = colorPalette()
    val yearlyEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, true)
    val monthlyEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, true)
    val globalEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_GLOBAL_ENABLED, true)
    val viewModel: RewindHomeViewModel = viewModel(factory = RewindHomeViewModel)
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    // The counter resets when the home leaves composition.
    val onLockedSpam = rememberLockedPeriodAction(navController)
    val onEmptyMonthSpam: () -> Unit = {
        Toaster.i(randomEmptyMonthMessage(EMPTY_MONTH_SPAM_MESSAGES))
    }
    // Saveable so the selected year survives a round-trip into the deck
    var selectedYear by rememberSaveable { mutableIntStateOf(-1) }
    var yearsOrder by rememberSaveable(saver = TolerantEnumStateSaver(SortOrder.Ascending)) { mutableStateOf(SortOrder.Ascending) }
    var monthsOrder by rememberSaveable(saver = TolerantEnumStateSaver(SortOrder.Ascending)) { mutableStateOf(SortOrder.Ascending) }

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    // Default to the newest year with data; keep the previous selection when it is still
    // valid (coming back from the deck).
    LaunchedEffect(uiState.years) {
        if (selectedYear !in uiState.years.map { it.year }) {
            selectedYear = uiState.years.firstOrNull()?.year ?: -1
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background0)
    ) {
        val showShimmer = (uiState.isLoading && uiState.years.isEmpty()) || forceLoadingShimmerPreview()
        val fallback = rememberRewindFallback(showShimmer, uiState.years.isEmpty())
        if (!showShimmer && uiState.years.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(rememberPageChromeContentPadding()),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.musical_notes),
                        contentDescription = null,
                        modifier = Modifier.size(42.dp),
                        tint = palette.textDisabled
                    )
                    Text(
                        text = stringResource(R.string.rewind_home_empty),
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            RewindHomeContent(
                years = fallback?.let(::listOf) ?: uiState.years,
                global = uiState.global ?: fallback?.let { RewindHomeGlobal(0, 0, it.topArtworks) },
                selectedYear = fallback?.year ?: selectedYear.takeIf { it != -1 } ?: uiState.years.first().year,
                shimmer = showShimmer,
                hasKnownYears = fallback == null,
                yearlyEnabled = yearlyEnabled,
                monthlyEnabled = monthlyEnabled,
                globalEnabled = globalEnabled,
                yearsOrder = yearsOrder,
                monthsOrder = monthsOrder,
                onYearOrderToggle = { yearsOrder = !yearsOrder },
                onMonthOrderToggle = { monthsOrder = !monthsOrder },
                onYearSelected = { selectedYear = it },
                onLockedSpam = onLockedSpam,
                onEmptyMonthSpam = onEmptyMonthSpam,
                onOpenDeck = { year, month ->
                    navController.navigate(
                        if (month == null) {
                            "${NavRoutes.rewind.name}?year=$year"
                        } else {
                            "${NavRoutes.rewind.name}?year=$year&month=$month"
                        }
                    )
                },
                onOpenGlobal = {
                    navController.navigate("${NavRoutes.rewind.name}?scope=global")
                }
            )
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
        ) {
            miniPlayer()
        }
    }
}

@Composable
private fun rememberLockedPeriodAction(navController: NavController): () -> Unit {
    var lockedSpam by remember { mutableStateOf(0) }
    return {
        val reply = nextLockedSpamReply(lockedSpam, LOCKED_SPAM_MESSAGES, R.string.rewind_home_locked_spam_kick)
        lockedSpam = if (reply.kicks) 0 else lockedSpam + 1
        // The app's in-app toaster (theme colors, main-thread, floating-nav-bar aware):
        // info toasts for the rotation, red for the final "stop".
        if (reply.kicks) Toaster.e(reply.messageRes) else Toaster.i(reply.messageRes)
        // The kick sends the user back (popBackStack() is a no-op from the root entry).
        if (reply.kicks) navController.popBackStack()
    }
}

@Composable
private fun rememberRewindFallback(showShimmer: Boolean, empty: Boolean): RewindHomeYear? =
    remember(showShimmer, empty) {
        if (!showShimmer || !empty) null else {
            val artworks = TopArtworks(null, null, null, null)
            val months = Month.entries.map { month ->
                MonthlyStat(month.getDisplayName(TextStyle.SHORT, Locale.getDefault()), 0, 0)
            }
            RewindHomeYear(Year.now().value, 0, 0, months, emptyList(), artworks)
        }
    }

/** The locked-period spam rotation (user decision, 2026-09-24): the funny replies to a locked month cell or year row being hammered, in order. */
internal val LOCKED_SPAM_MESSAGES = intArrayOf(
    R.string.rewind_home_locked_spam_1,
    R.string.rewind_home_locked_spam_2,
    R.string.rewind_home_locked_spam_3,
    R.string.rewind_home_locked_spam_4,
    R.string.rewind_home_locked_spam_5
)

/** The tap that reaches this count kicks the user back from the home (final message). */
internal const val LOCKED_SPAM_KICK_THRESHOLD = 6

/** One step of the spam rotation: [messageRes] to answer with, [kicks] = user sent back. */
internal data class LockedSpamReply(val messageRes: Int, val kicks: Boolean)

/**
 * Pure step of the locked-period spam rotation so it can be unit-tested without UI.
 * [spamCount] is the number of taps already answered: each tap below the threshold answers
 * with the next message of [messages]; the tap that reaches [threshold] kicks the user back
 * with [kickMessageRes] (the caller resets [spamCount] to 0 on [kicks]).
 */
internal fun nextLockedSpamReply(
    spamCount: Int,
    messages: IntArray,
    kickMessageRes: Int,
    threshold: Int = LOCKED_SPAM_KICK_THRESHOLD
): LockedSpamReply {
    val next = spamCount + 1
    return if (next >= threshold) {
        LockedSpamReply(kickMessageRes, kicks = true)
    } else {
        LockedSpamReply(messages[next - 1], kicks = false)
    }
}

/** The random replies to an empty finished month being tapped (user decision, 2026-09-24): each tap answers with a random sad one-liner (no rotation, no kick - nothing to protect there, just the joke). */
internal val EMPTY_MONTH_SPAM_MESSAGES = intArrayOf(
    R.string.rewind_home_month_empty_spam_1,
    R.string.rewind_home_month_empty_spam_2,
    R.string.rewind_home_month_empty_spam_3,
    R.string.rewind_home_month_empty_spam_4,
    R.string.rewind_home_month_empty_spam_5,
    R.string.rewind_home_month_empty_spam_6
)

/** Pure random pick of an empty-month reply so it can be unit-tested without UI: [nextIndex] is invoked with the list size and its result is reduced modulo it. */
internal fun randomEmptyMonthMessage(
    messages: IntArray,
    nextIndex: (Int) -> Int = { (0 until it).random() }
): Int {
    return messages[nextIndex(messages.size) % messages.size]
}
