package io.github.lookoutldz.bilifollower.dto

import java.time.Instant

/** [lastSyncedAt] is when a sync last persisted a snapshot, or null before the first sync. */
data class SyncStatusResponse(val lastSyncedAt: Instant?)
