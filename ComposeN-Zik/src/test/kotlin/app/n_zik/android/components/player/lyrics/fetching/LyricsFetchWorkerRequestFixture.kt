package app.n_zik.android.components.player.lyrics.fetching



internal object LyricsFetchWorkerRequestFixture {

    fun resetGlobals() {
        globalLastKaraokeAttemptMediaId = null
        globalLastSyncedAttemptMediaId = null
        globalLastUnSyncedAttemptMediaId = null
    }
}
