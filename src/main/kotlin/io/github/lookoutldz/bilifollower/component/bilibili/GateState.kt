package io.github.lookoutldz.bilifollower.component.bilibili

import java.time.Instant

enum class GateMode { OPEN, COOLDOWN, STOPPED }

data class GateStatus(val mode: GateMode, val cooldownUntil: Instant?, val consecutiveHits: Int)
