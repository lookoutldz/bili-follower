package io.github.lookoutldz.bilifollower.support

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateStateStore
import io.github.lookoutldz.bilifollower.component.bilibili.GateTuning
import io.github.lookoutldz.bilifollower.config.GateProperties
import io.github.lookoutldz.bilifollower.dto.AppSettings
import java.time.Clock
import java.time.Duration

/** Builds gates for unit tests: default settings and an in-memory store unless given. */
object TestGates {
	val DEFAULT_TUNING: GateTuning = GateTuning.of(AppSettings())

	fun gate(
		clock: Clock,
		sleeper: (Duration) -> Unit = {},
		store: GateStateStore = InMemoryGateStateStore(),
		tuning: () -> GateTuning = { DEFAULT_TUNING },
	): BilibiliGate = BilibiliGate(clock, sleeper, GateProperties(), tuning, store)
}
