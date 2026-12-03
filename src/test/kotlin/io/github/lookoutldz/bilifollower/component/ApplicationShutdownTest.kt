package io.github.lookoutldz.bilifollower.component

import org.junit.jupiter.api.Test
import org.springframework.context.support.GenericApplicationContext
import java.time.Duration
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class ApplicationShutdownTest {

	@Test
	fun closesTheContextThenExitsOnce() {
		val context = GenericApplicationContext().apply { refresh() }
		val exits = LinkedBlockingQueue<Int>()
		val shutdown = ApplicationShutdown(context, { exits.put(it) }, Duration.ZERO)

		shutdown.request()
		shutdown.request()

		assertEquals(0, exits.poll(5, TimeUnit.SECONDS))
		assertFalse(context.isActive)
		assertNull(exits.poll(200, TimeUnit.MILLISECONDS))
	}
}
