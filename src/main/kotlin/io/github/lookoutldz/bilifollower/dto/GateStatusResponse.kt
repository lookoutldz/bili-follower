package io.github.lookoutldz.bilifollower.dto

import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import java.time.Instant

/** Gate state for the client; [retryAfterSeconds] is set only while cooling down. */
data class GateStatusResponse(
	val mode: GateMode,
	val cooldownUntil: Instant?,
	val retryAfterSeconds: Long?,
	val consecutiveHits: Int,
)
