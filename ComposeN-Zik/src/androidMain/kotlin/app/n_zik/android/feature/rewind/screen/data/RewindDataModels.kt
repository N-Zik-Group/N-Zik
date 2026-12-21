package app.n_zik.android.feature.rewind.screen.data

import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song

data class TopSong(
    val song: Song,
    val minutes: Long,
    val playCount: Int
)

data class TopArtist(
    val artist: Artist,
    val minutes: Long,
    val songCount: Int
)

data class TopAlbum(
    val album: Album,
    val minutes: Long,
    val songCount: Int
)

data class TopPlaylist(
    val playlist: PlaylistPreview,
    val minutes: Long,
    val songCount: Int
)

data class MonthlyStat(
    val month: String,
    val minutes: Long,
    val plays: Int
)

data class CalendarDayStat(
    val day: Int,
    val minutes: Long,
    val plays: Int
)

data class DailyStat(
    val dayOfWeek: String,
    val minutes: Long,
    val plays: Int
)

data class HourlyStat(
    val hour: String,
    val minutes: Long,
    val plays: Int
)

data class ListeningStats(
    val totalPlays: Int,
    val totalMinutes: Long,
    val mostActiveDay: DailyStat?,
    val mostActiveHour: HourlyStat?,
    val mostActiveMonth: MonthlyStat?,
    val averageDailyMinutes: Double,
    val firstPlayDate: String?,
    val lastPlayDate: String?
)

data class RewindData(
    val topSongs: List<TopSong>,
    val topArtists: List<TopArtist>,
    val topAlbums: List<TopAlbum>,
    val topPlaylists: List<TopPlaylist>,

    val stats: ListeningStats,

    val monthlyStats: List<MonthlyStat>,

    val dailyStats: List<DailyStat>,

    val hourlyStats: List<HourlyStat>,

    val totalUniqueSongs: Int,
    val totalUniqueArtists: Int,
    val totalUniqueAlbums: Int,
    val totalUniquePlaylists: Int,

    val period: RewindPeriod,
    val daysWithMusic: Int,

    // Period label for the kickers: "2026" for the annual deck, "JANV. 2026" for a month
    val periodLabel: String,
    // Calendar days in the period: drives the listening-days ratio and the average
    val daysInPeriod: Int,
    // One entry per calendar day of the month (month deck only): the day-by-day chart
    val calendarDayStats: List<CalendarDayStat> = emptyList()
)

/** Top artwork per category for a Rewind window. Missing plays or artwork yield null. */
data class TopArtworks(
    val song: String?,
    val artist: String?,
    val album: String?,
    val playlist: PlaylistPreview?
)

/** Year totals and monthly collages. Months without plays stay at zero for the empty cells. */
data class RewindHomeYear(
    val year: Int,
    val minutes: Long,
    val plays: Int,
    val months: List<MonthlyStat>,
    // One collage set per calendar month (12, calendar order)
    val monthTopArtworks: List<TopArtworks>,
    // The year's own top items, shown in the year row
    val topArtworks: TopArtworks
)

/** Lifetime totals and collage. The home snapshot omits this row when there is no history. */
data class RewindHomeGlobal(
    val minutes: Long,
    val plays: Int,
    val topArtworks: TopArtworks
)

/** Home years with listening history, newest first, and the optional all-time row. */
data class RewindHomeData(
    val years: List<RewindHomeYear>,
    val global: RewindHomeGlobal?
)
