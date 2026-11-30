package io.github.lookoutldz.bilifollower.component.bilibili

import java.time.Instant

/** Immutable copy of the gate's persistent state; also the JSON shape saved by [GateStateStore]. */
data class GateSnapshot(
	val mode: GateMode = GateMode.OPEN,
	val cooldownUntil: Instant? = null,
	val consecutiveHits: Int = 0,
	val consecutiveSuccesses: Int = 0,
)
