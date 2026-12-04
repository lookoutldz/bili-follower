package io.github.lookoutldz.bilifollower.component

import org.junit.jupiter.api.Test
import org.springframework.context.support.GenericApplicationContext
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ApplicationShutdownTest {

	private val halts = LinkedBlockingQueue<Int>()

	@Test
	fun closesTheContextThenExitsOnce() {
		val context = GenericApplicationContext().apply { refresh() }
		val exits = LinkedBlockingQueue<Int>()
		val shutdown = ApplicationShutdown(context, { exits.put(it) }, Duration.ZERO, { halts.put(it) }, Duration.ofSeconds(30))

		shutdown.request()
		shutdown.request()

		assertEquals(0, exits.poll(5, TimeUnit.SECONDS))
		assertFalse(context.isActive)
		assertNull(exits.poll(200, TimeUnit.MILLISECONDS))
		assertNull(halts.poll(200, TimeUnit.MILLISECONDS))
	}

	@Test
	fun haltsWhenExitingHangs() {
		val context = GenericApplicationContext().apply { refresh() }
		// A shutdown hook that never finishes keeps exit from returning, as a Chromium stuck while starting does.
		val stuck = CountDownLatch(1)
		val shutdown = ApplicationShutdown(context, { stuck.await() }, Duration.ZERO, { halts.put(it) }, Duration.ofMillis(100))

		shutdown.request()

		assertEquals(0, halts.poll(5, TimeUnit.SECONDS))
		stuck.countDown()
	}
}
