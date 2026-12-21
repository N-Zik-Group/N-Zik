package app.n_zik.android.feature.rewind.screen.home

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.times
import app.n_zik.android.R
import app.n_zik.android.design.glass.actions.GlassSectionAction
import app.n_zik.android.design.glass.actions.GlassSectionActions
import app.n_zik.android.design.glass.controls.GlassFilterChip
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.design.layout.chipsViewport
import app.n_zik.android.feature.rewind.screen.slides.rewindCount
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.rewind.screen.data.RewindHomeGlobal
import app.n_zik.android.feature.rewind.screen.data.RewindHomeYear
import app.n_zik.android.feature.rewind.screen.data.TopArtworks
import app.n_zik.android.feature.rewind.screen.data.isMonthComplete
import app.n_zik.android.feature.rewind.screen.data.isYearComplete

/** The page body: a LazyColumn (like QuickPicks) holding the hero, the year rows and the month grid item. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RewindHomeContent(
    years: List<RewindHomeYear>,
    global: RewindHomeGlobal?,
    selectedYear: Int,
    shimmer: Boolean,
    hasKnownYears: Boolean,
    // Recap type toggles (spec GH-275): a disabled type is not offered - its items are skipped
    yearlyEnabled: Boolean,
    monthlyEnabled: Boolean,
    globalEnabled: Boolean,
    yearsOrder: SortOrder,
    monthsOrder: SortOrder,
    onYearOrderToggle: () -> Unit,
    onMonthOrderToggle: () -> Unit,
    onYearSelected: (Int) -> Unit,
    // The locked-period spam rotation (funny replies, then the kick - see the screen KDoc).
    onLockedSpam: () -> Unit,
    // The empty-month random replies (see the screen KDoc).
    onEmptyMonthSpam: () -> Unit,
    onOpenDeck: (year: Int, month: Int?) -> Unit,
    onOpenGlobal: () -> Unit
) {
    val palette = colorPalette()
    val yearsDisplay = if (yearsOrder == SortOrder.Descending) years else years.reversed()
    val selected = years.firstOrNull { it.year == selectedYear }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = rememberPageChromeContentPadding(
            PaddingValues(start = 20.dp, end = 20.dp, bottom = Dimensions.bottomSpacer + 10.dp)
        )
    ) {
        item(key = "hero") {
            HeaderWithIcon(
                title = stringResource(R.string.rewind_home_title),
                iconId = R.drawable.ic_launcher_monochrome,
                enabled = false,
                showIcon = true,
                modifier = Modifier,
                onClick = {}
            )
            SettingsDescription(
                text = stringResource(R.string.rewind_home_tagline),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
        }

        if (globalEnabled) {
            global?.let { allTime ->
                item(key = "all_time") {
                    Column(modifier = Modifier.animateItem()) {
                        RewindHomeYearRow(
                            label = stringResource(R.string.rewind_home_all_time),
                            stats = rewindCount(R.plurals.rewind_home_year_play_count, allTime.plays.toLong(), rewindHomeDuration(allTime.minutes)),
                            tops = allTime.topArtworks,
                            // All time has no ending: never locked.
                            locked = false,
                            shimmer = shimmer,
                            onClick = onOpenGlobal
                        )
                        Spacer(Modifier.height(22.dp))
                    }
                }
            }
        }

        if (yearlyEnabled) {
            item(key = "years_header") {
                RewindHomeSectionHeader(
                    text = stringResource(R.string.rewind_home_years),
                    order = yearsOrder,
                    onToggleOrder = onYearOrderToggle
                )
            }
            items(yearsDisplay, key = { it.year }) { year ->
                Column(modifier = Modifier.animateItem()) {
                    // Locked recaps hide stats and artwork until the year is complete.
                    val yearLocked = !isYearComplete(year.year)
                    RewindHomeYearRow(
                        label = year.year.toString(),
                        // The locked year shows "LOCKED" instead of its (spoiling) stats -
                        // same anti-spoiler decision as the album previews.
                        stats = if (yearLocked) {
                            stringResource(R.string.rewind_home_locked)
                        } else {
                            rewindCount(R.plurals.rewind_home_year_play_count, year.plays.toLong(), rewindHomeDuration(year.minutes))
                        },
                        tops = year.topArtworks,
                        locked = yearLocked,
                        shimmer = shimmer,
                        // Opens the year deck only - the month grid and its chips below keep
                        // their current selection (the chips are the way to switch years there).
                        onClick = { if (!yearLocked) onOpenDeck(year.year, null) },
                        onLockedTap = onLockedSpam
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            item(key = "years_spacing") { Spacer(Modifier.height(14.dp)) }
        }

        if (monthlyEnabled) {
            item(key = "months_header") {
                RewindHomeSectionHeader(
                    text = stringResource(R.string.rewind_home_months_of, selectedYear.toString()),
                    order = monthsOrder,
                    onToggleOrder = onMonthOrderToggle
                )
            }
            item(key = "year_chips") {
                Row(
                    modifier = Modifier
                        .chipsViewport(20.dp)
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Chips keep the stable data order (newest first) - the year sort above only
                    // reorders the year rows, never the chips.
                    years.forEach { year ->
                        GlassFilterChip(
                            label = { RewindValueText(!hasKnownYears, year.year.toString()) },
                            selected = year.year == selectedYear,
                            enabled = hasKnownYears,
                            shape = uiRoundnessShape(),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colorPalette().background1,
                                labelColor = colorPalette().text,
                                selectedContainerColor = colorPalette().accent,
                                selectedLabelColor = colorPalette().onAccent,
                            ),
                            onClick = { onYearSelected(year.year) }
                        )
                    }
                }
            }

            selected?.let { year ->
                // The month keys stay the same between years, so the grid crossfades by year.
                item(key = "months_grid") {
                    Crossfade(
                        targetState = year.year,
                        modifier = Modifier.fillMaxWidth()
                    ) { yearKey ->
                        val yearOfKey = years.firstOrNull { it.year == yearKey } ?: return@Crossfade
                        // The calendar month number still drives navigation after sorting.
                        val monthEntries = yearOfKey.months
                            .mapIndexed { index, month -> index to month }
                            .let { if (monthsOrder == SortOrder.Descending) it.reversed() else it }

                        // The inner lazy grid needs a finite height inside the scrollable page.
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val spacing = 10.dp
                            val cellWidth = (maxWidth - 2 * spacing) / 3
                            val gridHeight = 4 * (cellWidth / 0.92f) + 3 * spacing + 6.dp
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                flingBehavior = ScrollableDefaults.flingBehavior(),
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                                verticalArrangement = Arrangement.spacedBy(spacing),
                                contentPadding = PaddingValues(top = 6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(gridHeight)
                            ) {
                                items(monthEntries, key = { it.first + 1 }) { entry ->
                                    val (index, month) = entry
                                    RewindHomeMonthCell(
                                        modifier = Modifier.animateItem(),
                                        shimmer = shimmer,
                                        month = month,
                                        empty = month.plays == 0,
                                        // Locked until the month is fully over (the in-progress
                                        // and the future months): no stats, no deck navigation.
                                        locked = !isMonthComplete(yearOfKey.year, index + 1),
                                        tops = yearOfKey.monthTopArtworks.getOrNull(index)
                                            ?: TopArtworks(null, null, null, null),
                                        onClick = { onOpenDeck(yearOfKey.year, index + 1) },
                                        onLockedTap = onLockedSpam,
                                        onEmptyTap = onEmptyMonthSpam
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RewindHomeSectionHeader(
    text: String,
    order: SortOrder,
    onToggleOrder: () -> Unit
) {
    val palette = colorPalette()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            color = palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.1.sp
        )
        RewindHomeSortArrow(order = order, onToggle = onToggleOrder)
    }
}

/** The section sort arrow rotates with the active order. */
@Composable
private fun RewindHomeSortArrow(
    order: SortOrder,
    onToggle: () -> Unit
) {
    GlassSectionActions(
        actions = listOf(
            GlassSectionAction(
                icon = R.drawable.arrow_up,
                contentDescription = stringResource(R.string.library_sort_order_title),
                iconModifier = Modifier.graphicsLayer { rotationZ = order.rotationZ },
                nativeColor = colorPalette().text,
                onClick = onToggle,
            )
        ),
    )
}
