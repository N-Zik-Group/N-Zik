package app.n_zik.android.feature.player.components.lyrics.fetching



internal object LyricsFetchWorkerRequestFixture {

    fun resetGlobals() {
        globalLastKaraokeAttemptMediaId = null
        globalLastSyncedAttemptMediaId = null
        globalLastUnSyncedAttemptMediaId = null
    }
}
