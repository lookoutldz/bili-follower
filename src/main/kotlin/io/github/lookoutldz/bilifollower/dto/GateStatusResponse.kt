package io.github.lookoutldz.bilifollower.dto

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import java.time.Instant

/** Gate state for the client; [retryAfterSeconds] is set only while cooling down. */
data class GateStatusResponse(
	val mode: GateMode,
	val cooldownUntil: Instant?,
	val retryAfterSeconds: Long?,
	val consecutiveHits: Int,
) {
	companion object {
		/** The gate's current state, read without waiting for an in-flight request. */
		fun of(gate: BilibiliGate): GateStatusResponse {
			val status = gate.status()
			val remaining = if (status.mode == GateMode.COOLDOWN) gate.cooldownRemaining() else null
			return GateStatusResponse(
				status.mode, status.cooldownUntil, remaining?.seconds?.coerceAtLeast(0), status.consecutiveHits,
			)
		}
	}
}
