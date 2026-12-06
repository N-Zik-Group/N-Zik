package app.n_zik.android.core.maintenance

import android.content.Context
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.core.migration.DbCleanup
import app.n_zik.android.core.migration.NameConvergence
import app.n_zik.android.core.migration.SameNameArtistDedup
import app.n_zik.android.utils.coroutines.NzikDispatchers

/** Clears stale boot results before launching the ordered maintenance passes. */
internal fun startMaintenanceBootChain(context: Context) {
    // Downstream passes read their predecessors’ writes.
    MaintenanceStateStore.wipeAll(context)
    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
        runCatching { DbCleanup.runPass(context) }
            .onSuccess { result ->
                // A failed state write must allow the remaining passes to run.
                runCatching {
                    MaintenanceStateStore.saveDbCleanup(
                        context,
                        MaintenanceDbCleanupState(
                            System.currentTimeMillis(),
                            result.removed,
                            result.removedLinks,
                        ),
                    )
                }.onFailure { Timber.tag("MainApplication").w(it, "Could not persist the artist link cleanup state") }
            }
            .onFailure { Timber.tag("MainApplication").e(it, "Artist link cleanup failed (retry on next launch)") }
        runCatching { SameNameArtistDedup.runPass(context) }
            .onSuccess { result ->
                runCatching {
                    MaintenanceStateStore.saveDedup(
                        context,
                        MaintenanceDedupState(
                            timestamp = System.currentTimeMillis(),
                            groups = result.groups,
                            resolved = result.resolved,
                            songResolved = result.songResolved,
                            merged = result.merged,
                            flagged = result.flagged,
                            skipped = result.skipped,
                            deferred = result.deferred,
                            localKept = result.localKept,
                            records = result.records,
                        ),
                    )
                }.onFailure { Timber.tag("MainApplication").w(it, "Could not persist the same-name dedup state") }
            }
            .onFailure { Timber.tag("MainApplication").e(it, "Same-name artist dedup failed (retry on next launch)") }
        runCatching { NameConvergence.runPass() }
            .onSuccess { summary ->
                runCatching {
                    MaintenanceStateStore.saveConvergence(
                        context,
                        MaintenanceConvergenceState(System.currentTimeMillis(), summary),
                    )
                }.onFailure { Timber.tag("MainApplication").w(it, "Could not persist the name convergence state") }
            }
            .onFailure { Timber.tag("MainApplication").e(it, "Name convergence failed (retry on next launch)") }
    }
}
