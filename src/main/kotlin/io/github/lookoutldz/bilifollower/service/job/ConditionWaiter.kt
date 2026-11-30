package io.github.lookoutldz.bilifollower.service.job

import java.time.Duration
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** [Waiter] backed by a [ReentrantLock] condition (no virtual-thread pinning). A wake is never lost. */
class ConditionWaiter : Waiter {
	private val lock = ReentrantLock()
	private val condition = lock.newCondition()
	private var signalled = false // guarded by lock

	override fun await(timeout: Duration): WakeReason = lock.withLock {
		var nanos = timeout.toNanos()
		try {
			while (!signalled && nanos > 0) nanos = condition.awaitNanos(nanos)
		} catch (_: InterruptedException) {
			Thread.currentThread().interrupt()
			return WakeReason.WOKEN
		}
		if (!signalled) return WakeReason.ELAPSED
		signalled = false
		WakeReason.WOKEN
	}

	override fun wake() = lock.withLock {
		signalled = true
		condition.signalAll()
	}
}
