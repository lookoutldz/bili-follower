package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.config.GateProperties
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.exception.RiskCooldownException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Single choke point for every Bilibili request: serializes calls, enforces a minimum interval
 * between them, and applies exponential-backoff cooldown after risk-control hits.
 * State is in memory only. A [ReentrantLock] is used instead of `synchronized` to avoid pinning virtual threads.
 */
class BilibiliGate(
	private val clock: Clock,
	private val sleeper: (Duration) -> Unit,
	private val props: GateProperties,
) {
	private val lock = ReentrantLock()

	// All fields below are guarded by [lock].
	private var mode = GateMode.OPEN
	private var cooldownUntil: Instant? = null
	private var consecutiveHits = 0
	private var consecutiveSuccesses = 0
	private var lastCallEnd: Instant? = null

	/**
	 * Runs [block] through the gate, serialized and spaced by the minimum interval.
	 *
	 * Exempt calls (e.g. nav, QR-login polling) never change gate state in any mode: they are not counted as
	 * successes or risk hits, never start/extend a cooldown and never reopen the gate. They still take the lock
	 * and respect the minimum interval, and a [RiskControlException] from them is rethrown unchanged.
	 */
	fun <T> execute(exempt: Boolean = false, block: () -> T): T = lock.withLock {
		if (exempt) {
			waitMinInterval()
			try {
				return@withLock block()
			} finally {
				lastCallEnd = clock.instant()
			}
		}
		reopenIfCooldownExpired()
		when (mode) {
			GateMode.STOPPED -> throw RiskCooldownException(null)
			GateMode.COOLDOWN -> throw RiskCooldownException(
				// COOLDOWN always has cooldownUntil set (see recordRiskHit).
				Duration.between(clock.instant(), requireNotNull(cooldownUntil)),
			)
			GateMode.OPEN -> Unit
		}
		waitMinInterval()
		try {
			val result = block()
			recordSuccess()
			result
		} catch (e: RiskControlException) {
			recordRiskHit()
			throw e
		} finally {
			lastCallEnd = clock.instant()
		}
	}

	fun status(): GateStatus = lock.withLock {
		reopenIfCooldownExpired()
		GateStatus(mode, cooldownUntil, consecutiveHits)
	}

	/** Time left in the current cooldown; null unless the gate is in COOLDOWN. */
	fun cooldownRemaining(): Duration? = lock.withLock {
		reopenIfCooldownExpired()
		cooldownUntil?.let { Duration.between(clock.instant(), it) }
	}

	fun resumeManually() = lock.withLock {
		mode = GateMode.OPEN
		cooldownUntil = null
		consecutiveHits = 0
		consecutiveSuccesses = 0
	}

	private fun reopenIfCooldownExpired() {
		val until = cooldownUntil
		if (mode == GateMode.COOLDOWN && until != null && !clock.instant().isBefore(until)) {
			mode = GateMode.OPEN
			cooldownUntil = null
		}
	}

	/** Waits out the rest of the minimum interval. Capped so a backwards wall-clock jump cannot hold the lock longer. */
	private fun waitMinInterval() {
		val last = lastCallEnd ?: return
		val wait = minOf(props.minInterval.minus(Duration.between(last, clock.instant())), props.minInterval)
		if (!wait.isNegative && !wait.isZero) sleeper(wait)
	}

	private fun recordSuccess() {
		consecutiveSuccesses++
		if (consecutiveSuccesses >= props.resetAfterSuccesses) {
			consecutiveHits = 0
			consecutiveSuccesses = 0
		}
	}

	private fun recordRiskHit() {
		consecutiveHits++
		consecutiveSuccesses = 0
		if (consecutiveHits >= props.maxConsecutiveHits) {
			mode = GateMode.STOPPED
			cooldownUntil = null
			return
		}
		val factor = 1L shl (consecutiveHits - 1).coerceAtMost(30)
		val cooldown = minOf(props.baseCooldown.multipliedBy(factor), props.maxCooldown)
		mode = GateMode.COOLDOWN
		cooldownUntil = clock.instant().plus(cooldown)
	}
}
