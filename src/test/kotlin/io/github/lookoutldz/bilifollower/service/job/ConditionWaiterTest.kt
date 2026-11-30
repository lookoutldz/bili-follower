package io.github.lookoutldz.bilifollower.service.job

import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConditionWaiterTest {

	private val waiter = ConditionWaiter()

	@Test
	fun elapsesAfterTimeout() {
		assertEquals(WakeReason.ELAPSED, waiter.await(Duration.ofMillis(20)))
	}

	@Test
	fun wakeBeforeAwaitIsNotLostAndIsConsumedOnce() {
		waiter.wake()

		assertEquals(WakeReason.WOKEN, waiter.await(Duration.ofSeconds(10)))
		assertEquals(WakeReason.ELAPSED, waiter.await(Duration.ofMillis(1)))
	}

	@Test
	fun wakeFromAnotherThreadEndsALongWait() {
		val started = System.nanoTime()
		Thread.ofVirtual().start {
			Thread.sleep(50)
			waiter.wake()
		}

		assertEquals(WakeReason.WOKEN, waiter.await(Duration.ofSeconds(30)))
		assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(5))
	}
}
