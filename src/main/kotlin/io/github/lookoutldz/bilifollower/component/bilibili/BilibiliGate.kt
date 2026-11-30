package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.config.GateProperties
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.exception.RiskCooldownException
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Single choke point for every Bilibili request: serializes calls, enforces a minimum interval
 * between them, and applies exponential-backoff cooldown after risk-control hits.
 *
 * State is restored from [store] on creation and saved after every change. Saving and listener notification happen
 * after the gate lock is released, on the thread that made the change: the lock never waits for the database (the
 * SQLite pool has one connection, which a thread waiting on the gate may hold). Each change publishes an immutable,
 * versioned snapshot; [status] and [cooldownRemaining] read it without taking the lock.
 * A [ReentrantLock] is used instead of `synchronized` to avoid pinning virtual threads.
 */
class BilibiliGate(
	private val clock: Clock,
	private val sleeper: (Duration) -> Unit,
	private val props: GateProperties,
	private val tuning: () -> GateTuning,
	private val store: GateStateStore,
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val lock = ReentrantLock()

	// All fields below up to `published` are guarded by [lock].
	private var mode: GateMode
	private var cooldownUntil: Instant?
	private var consecutiveHits: Int
	private var consecutiveSuccesses: Int
	private var lastCallEnd: Instant? = null

	/** Latest state; written only under [lock], read anywhere. */
	@Volatile
	private var published: Published

	/** Serializes saves so an older snapshot never overwrites a newer one. Never held while taking [lock]. */
	private val saveLock = ReentrantLock()
	private var savedVersion = 0L // guarded by [saveLock]

	private val listeners = CopyOnWriteArrayList<(GateStatus) -> Unit>()

	init {
		val restored = restore()
		mode = restored.mode
		cooldownUntil = restored.cooldownUntil
		consecutiveHits = restored.consecutiveHits
		consecutiveSuccesses = restored.consecutiveSuccesses
		published = Published(0, restored)
	}

	/**
	 * Runs [block] through the gate, serialized and spaced by the minimum interval.
	 *
	 * Exempt calls (e.g. nav, QR-login polling) never change gate state in any mode: they are not counted as
	 * successes or risk hits, never start/extend a cooldown and never reopen the gate. They still take the lock
	 * and respect the minimum interval, and a [RiskControlException] from them is rethrown unchanged.
	 */
	fun <T> execute(exempt: Boolean = false, block: () -> T): T {
		if (exempt) {
			return lock.withLock {
				waitMinInterval()
				try {
					block()
				} finally {
					lastCallEnd = clock.instant()
				}
			}
		}
		// Read before locking, so a provider that touches the database never runs under the lock.
		val tuning = tuning()
		return changing { executeLocked(tuning, block) }
	}

	/** Current state, without waiting for an in-flight request. An expired cooldown reads as OPEN. */
	fun status(): GateStatus {
		val s = effective(published.snapshot)
		return GateStatus(s.mode, s.cooldownUntil, s.consecutiveHits)
	}

	/** Time left in the current cooldown; null unless the gate is in COOLDOWN. Does not wait for the lock. */
	fun cooldownRemaining(): Duration? = effective(published.snapshot).cooldownUntil?.let { Duration.between(clock.instant(), it) }

	/**
	 * Records a risk-control hit seen outside [execute]'s non-exempt path (e.g. an exempt nav prefetch for WBI keys
	 * answered with risk control), with the same accounting as a non-exempt hit: starts or extends the backoff, or
	 * STOPs the gate at the threshold. Only applies while the gate is OPEN; in COOLDOWN or STOPPED a backoff already
	 * holds, and nothing changes. Waits for an in-flight request, so it must not be called while holding the gate.
	 */
	fun recordRiskHit() {
		// Read before locking, so a provider that touches the database never runs under the lock.
		val tuning = tuning()
		changing {
			reopenIfCooldownExpired()
			if (mode == GateMode.OPEN) registerHitLocked(tuning)
		}
	}

	fun resumeManually() = changing {
		mode = GateMode.OPEN
		cooldownUntil = null
		consecutiveHits = 0
		consecutiveSuccesses = 0
	}

	/** Registers [listener], called after each state change outside the gate lock. Its exceptions are logged. */
	fun onChange(listener: (GateStatus) -> Unit) {
		listeners += listener
	}

	private fun <T> executeLocked(tuning: GateTuning, block: () -> T): T {
		reopenIfCooldownExpired()
		when (mode) {
			GateMode.STOPPED -> throw RiskCooldownException(null)
			GateMode.COOLDOWN -> throw RiskCooldownException(
				// COOLDOWN always has cooldownUntil set (see registerHitLocked and restore).
				Duration.between(clock.instant(), requireNotNull(cooldownUntil)),
			)
			GateMode.OPEN -> Unit
		}
		waitMinInterval()
		try {
			val result = block()
			recordSuccess()
			return result
		} catch (e: RiskControlException) {
			registerHitLocked(tuning)
			throw e
		} finally {
			lastCallEnd = clock.instant()
		}
	}

	/**
	 * Runs [action] under the lock and publishes the resulting state if it changed, even when [action] throws.
	 * After releasing the lock, saves the state and notifies listeners.
	 */
	private fun <T> changing(action: () -> T): T {
		var changed = false
		try {
			return lock.withLock {
				try {
					action()
				} finally {
					changed = publishLocked()
				}
			}
		} finally {
			if (changed) afterChange()
		}
	}

	private fun publishLocked(): Boolean {
		val current = GateSnapshot(mode, cooldownUntil, consecutiveHits, consecutiveSuccesses)
		val last = published
		if (current == last.snapshot) return false
		published = Published(last.version + 1, current)
		return true
	}

	private fun afterChange() {
		persistLatest()
		val status = status()
		for (listener in listeners) {
			try {
				listener(status)
			} catch (e: Exception) {
				log.warn("Gate listener failed", e)
			}
		}
	}

	/**
	 * Saves the latest published snapshot unless a newer or equal version is already saved. A thread that finds
	 * another one saving leaves it to that thread, which re-checks for newer versions after it finishes.
	 */
	private fun persistLatest() {
		while (saveLock.tryLock()) {
			val target = published
			try {
				if (target.version <= savedVersion) return
				store.save(target.snapshot)
				savedVersion = target.version
			} catch (e: Exception) {
				log.warn("Failed to save gate state", e)
			} finally {
				saveLock.unlock()
			}
			if (published.version <= target.version) return
		}
	}

	private fun restore(): GateSnapshot {
		val stored = try {
			store.load()
		} catch (e: Exception) {
			log.warn("Failed to load gate state, starting open", e)
			null
		} ?: return GateSnapshot()
		// A COOLDOWN without an end cannot be honoured; treat it as expired.
		val valid = if (stored.mode == GateMode.COOLDOWN && stored.cooldownUntil == null) {
			stored.copy(mode = GateMode.OPEN)
		} else {
			stored
		}
		return effective(valid)
	}

	/** [s] with an expired cooldown turned into OPEN; counters are kept. */
	private fun effective(s: GateSnapshot): GateSnapshot {
		val until = s.cooldownUntil
		if (s.mode == GateMode.COOLDOWN && until != null && !clock.instant().isBefore(until)) {
			return s.copy(mode = GateMode.OPEN, cooldownUntil = null)
		}
		return s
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

	/** Successes only matter while there are hits to reset; not counting otherwise avoids a save per request. */
	private fun recordSuccess() {
		if (consecutiveHits == 0) return
		consecutiveSuccesses++
		if (consecutiveSuccesses >= props.resetAfterSuccesses) {
			consecutiveHits = 0
			consecutiveSuccesses = 0
		}
	}

	private fun registerHitLocked(tuning: GateTuning) {
		consecutiveHits++
		consecutiveSuccesses = 0
		if (consecutiveHits >= tuning.maxConsecutiveHits) {
			mode = GateMode.STOPPED
			cooldownUntil = null
			return
		}
		mode = GateMode.COOLDOWN
		cooldownUntil = clock.instant().plus(cooldownFor(consecutiveHits, tuning))
	}

	/** base × 2^(hits-1), capped at max; doubles stepwise so large settings cannot overflow. */
	private fun cooldownFor(hits: Int, tuning: GateTuning): Duration {
		var cooldown = tuning.baseCooldown
		var doublings = hits - 1
		while (doublings > 0 && cooldown < tuning.maxCooldown) {
			cooldown = cooldown.multipliedBy(2)
			doublings--
		}
		return minOf(cooldown, tuning.maxCooldown)
	}

	private data class Published(val version: Long, val snapshot: GateSnapshot)
}
