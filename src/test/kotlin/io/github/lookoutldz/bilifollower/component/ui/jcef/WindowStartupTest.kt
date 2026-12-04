package io.github.lookoutldz.bilifollower.component.ui.jcef

import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowStartupTest {

	private val shown = CopyOnWriteArrayList<String>()
	private val discarded = LinkedBlockingQueue<Pair<String, String?>>()

	private fun start(
		timeout: Duration = Duration.ofSeconds(5),
		startEngine: () -> String = { "engine" },
		createWindow: (String) -> String = { "window" },
	) = startWithin(
		timeout = timeout,
		startEngine = startEngine,
		onUiThread = { it() },
		createWindow = createWindow,
		showWindow = { _, window -> shown += window },
		discard = { engine, window -> discarded.put(engine to window) },
	)

	@Test
	fun showsTheWindowAndHandsBothOver() {
		assertEquals("engine" to "window", start())
		assertEquals(listOf("window"), shown)
		assertNull(discarded.poll(200, TimeUnit.MILLISECONDS))
	}

	@Test
	fun engineReadyAfterTheTimeoutIsDiscardedWithoutAWindow() {
		val release = CountDownLatch(1)
		val windows = CopyOnWriteArrayList<String>()

		assertFailsWith<TimeoutException> {
			start(
				timeout = Duration.ofMillis(100),
				startEngine = { release.await(); "engine" },
				createWindow = { windows += it; "window" },
			)
		}
		release.countDown()

		assertEquals("engine" to null, discarded.poll(5, TimeUnit.SECONDS))
		assertTrue(windows.isEmpty())
		assertTrue(shown.isEmpty())
	}

	@Test
	fun windowReadyAfterTheTimeoutIsDiscardedUnshown() {
		val release = CountDownLatch(1)

		assertFailsWith<TimeoutException> {
			start(timeout = Duration.ofMillis(100), createWindow = { release.await(); "window" })
		}
		release.countDown()

		assertEquals("engine" to "window", discarded.poll(5, TimeUnit.SECONDS))
		assertTrue(shown.isEmpty())
	}

	@Test
	fun windowThatCannotOpenDiscardsTheEngine() {
		val failure = assertFailsWith<IllegalStateException> {
			start(createWindow = { error("no window") })
		}

		assertEquals("no window", failure.cause?.message)
		assertEquals("engine" to null, discarded.poll(5, TimeUnit.SECONDS))
		assertTrue(shown.isEmpty())
	}

	@Test
	fun engineThatCannotStartIsReported() {
		val failure = assertFailsWith<IllegalStateException> {
			start(startEngine = { throw UnsatisfiedLinkError("no libcef") })
		}

		assertTrue(failure.cause is UnsatisfiedLinkError)
		assertNull(discarded.poll(200, TimeUnit.MILLISECONDS))
	}
}
