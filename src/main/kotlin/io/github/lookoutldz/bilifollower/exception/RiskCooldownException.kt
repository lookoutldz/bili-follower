package io.github.lookoutldz.bilifollower.exception

import java.time.Duration

/** Thrown by the gate when it refuses a request. [remaining] is null when the gate is STOPPED. */
class RiskCooldownException(val remaining: Duration?) : RuntimeException(
	if (remaining == null) "Bilibili requests are stopped until the application restarts"
	else "Bilibili requests are cooling down, remaining=$remaining",
)
