package io.github.lookoutldz.bilifollower.component.ui

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.github.lookoutldz.bilifollower.config.AppProperties
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.slf4j.LoggerFactory
import org.springframework.boot.SpringApplication
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.web.server.WebServer
import org.springframework.boot.web.server.context.ConfigurableWebServerApplicationContext
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UiManagerTest {

	private val url = "http://localhost:9123/"

	/**
	 * A [Ui] that records what it was asked to do. [startFailure] and [closeFailure] are thrown from those calls;
	 * [closeBlocker] makes `close` wait until it is released.
	 */
	private class FakeUi(
		private val startFailure: Throwable? = null,
		private val closeFailure: Throwable? = null,
		private val closeBlocker: CountDownLatch? = null,
	) : Ui {
		val started = mutableListOf<String>()
		var shown = 0
		private val closeCalls = AtomicInteger()
		private val closeCalled = CountDownLatch(1)

		val closed get() = closeCalls.get()

		/** Waits briefly for `close`, which the manager may call from another thread. */
		fun awaitClose() = closeCalled.await(5, TimeUnit.SECONDS)

		override fun start(url: String) {
			started += url
			startFailure?.let { throw it }
		}

		override fun show() {
			shown++
		}

		override fun close() {
			closeCalls.incrementAndGet()
			closeCalled.countDown()
			closeBlocker?.await()
			closeFailure?.let { throw it }
		}
	}

	private fun event(port: Int): ApplicationReadyEvent {
		val server = mock(WebServer::class.java)
		`when`(server.port).thenReturn(port)
		val context = mock(ConfigurableWebServerApplicationContext::class.java)
		`when`(context.webServer).thenReturn(server)
		return ApplicationReadyEvent(SpringApplication(), emptyArray(), context, Duration.ZERO)
	}

	private fun manager(mode: UiMode, browser: FakeUi, window: FakeUi, windowAvailable: Boolean = true) =
		UiManager(AppProperties(ui = mode), { browser }, { window }, { windowAvailable })

	@Test
	fun resolvesEveryMode() {
		assertEquals(UiKind.WINDOW, resolveUiKind(UiMode.AUTO, windowAvailable = true))
		assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.AUTO, windowAvailable = false))
		assertEquals(UiKind.WINDOW, resolveUiKind(UiMode.WINDOW, windowAvailable = true))
		assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.WINDOW, windowAvailable = false))
		assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.BROWSER, windowAvailable = true))
		assertEquals(UiKind.NONE, resolveUiKind(UiMode.NONE, windowAvailable = true))
	}

	@Test
	fun windowModeStartsTheWindow() {
		val browser = FakeUi()
		val window = FakeUi()
		val manager = manager(UiMode.WINDOW, browser, window)

		manager.onReady(event(9123))

		assertEquals(listOf(url), window.started)
		assertTrue(browser.started.isEmpty())
		assertEquals(UiKind.WINDOW, manager.kind)
	}

	@Test
	fun windowFailureFallsBackToBrowser() {
		val browser = FakeUi()
		val window = FakeUi(startFailure = IllegalStateException("no window"))
		val manager = manager(UiMode.WINDOW, browser, window)

		manager.onReady(event(9123))

		assertEquals(listOf(url), browser.started)
		assertEquals(UiKind.BROWSER, manager.kind)
		assertTrue(window.awaitClose())
	}

	@Test
	fun windowThatFailsToCloseStillFallsBackToBrowser() {
		val browser = FakeUi()
		val window = FakeUi(startFailure = IllegalStateException("no window"), closeFailure = IllegalStateException("cannot close"))
		val manager = manager(UiMode.WINDOW, browser, window)

		manager.start(url)

		assertTrue(window.awaitClose())
		assertEquals(listOf(url), browser.started)
		assertEquals(UiKind.BROWSER, manager.kind)
	}

	@Test
	fun windowWhoseCloseBlocksDoesNotDelayTheBrowser() {
		val browser = FakeUi()
		val release = CountDownLatch(1)
		val window = FakeUi(startFailure = IllegalStateException("no window"), closeBlocker = release)
		val manager = manager(UiMode.WINDOW, browser, window)

		try {
			assertTimeoutPreemptively(Duration.ofSeconds(2)) { manager.start(url) }

			assertEquals(listOf(url), browser.started)
			assertEquals(UiKind.BROWSER, manager.kind)
			assertTrue(window.awaitClose())
		} finally {
			release.countDown()
		}
	}

	@Test
	fun windowStartErrorStillFallsBackToBrowser() {
		val browser = FakeUi()
		val window = FakeUi(startFailure = NoClassDefFoundError("org/cef/CefApp"))
		val manager = manager(UiMode.WINDOW, browser, window)

		manager.start(url)

		assertEquals(listOf(url), browser.started)
		assertEquals(UiKind.BROWSER, manager.kind)
	}

	@Test
	fun windowCloseErrorStillFallsBackToBrowser() {
		val browser = FakeUi()
		val window = FakeUi(
			startFailure = IllegalStateException("no window"),
			closeFailure = NoClassDefFoundError("org/cef/CefClient"),
		)
		val manager = manager(UiMode.WINDOW, browser, window)

		manager.start(url)

		assertTrue(window.awaitClose())
		assertEquals(listOf(url), browser.started)
		assertEquals(UiKind.BROWSER, manager.kind)
	}

	@Test
	fun windowFactoryErrorStillFallsBackToBrowser() {
		val browser = FakeUi()
		val manager = UiManager(
			AppProperties(ui = UiMode.WINDOW),
			{ browser },
			{ throw NoClassDefFoundError("javax/swing/JFrame") },
			{ true },
		)

		manager.start(url)

		assertEquals(listOf(url), browser.started)
		assertEquals(UiKind.BROWSER, manager.kind)
	}

	@Test
	fun virtualMachineErrorIsNotSwallowed() {
		val browser = FakeUi()
		val manager = manager(UiMode.WINDOW, browser, FakeUi(startFailure = OutOfMemoryError("test")))

		assertFailsWith<OutOfMemoryError> { manager.start(url) }
		assertTrue(browser.started.isEmpty())
	}

	@Test
	fun windowModeWithoutJcefBundleWarnsAndUsesTheBrowser() {
		val browser = FakeUi()
		val window = FakeUi()
		val manager = manager(UiMode.WINDOW, browser, window, windowAvailable = false)

		val warnings = captureWarnings { manager.start(url) }

		assertEquals(listOf(url), browser.started)
		assertTrue(window.started.isEmpty())
		assertEquals(UiKind.BROWSER, manager.kind)
		assertTrue(warnings.any { "JCEF bundle" in it }, "warnings: $warnings")
	}

	@Test
	fun autoModeWithoutJcefBundleUsesTheBrowserQuietly() {
		val browser = FakeUi()
		val manager = manager(UiMode.AUTO, browser, FakeUi(), windowAvailable = false)

		val warnings = captureWarnings { manager.start(url) }

		assertEquals(listOf(url), browser.started)
		assertTrue(warnings.isEmpty(), "warnings: $warnings")
	}

	@Test
	fun logsWhenWindowOpens() {
		val manager = manager(UiMode.WINDOW, FakeUi(), FakeUi())

		val logs = captureLogs { manager.start(url) }

		assertTrue(logs.any { it.level == Level.INFO && it.formattedMessage == "App window opened" }, "logs: $logs")
		assertTrue(logs.none { it.level.isGreaterOrEqual(Level.WARN) }, "logs: $logs")
	}

	@Test
	fun showGoesToTheActiveUi() {
		val browser = FakeUi()
		val window = FakeUi()
		val manager = manager(UiMode.WINDOW, browser, window)
		manager.start(url)

		manager.show()

		assertEquals(1, window.shown)
		assertEquals(0, browser.shown)
	}

	@Test
	fun noneModeShowsNothing() {
		val browser = FakeUi()
		val window = FakeUi()
		val manager = manager(UiMode.NONE, browser, window)

		manager.start(url)
		manager.show()

		assertTrue(browser.started.isEmpty() && window.started.isEmpty())
		assertEquals(0, browser.shown + window.shown)
		assertEquals(UiKind.NONE, manager.kind)
	}

	@Test
	fun destroyClosesTheActiveUi() {
		val window = FakeUi()
		val manager = manager(UiMode.WINDOW, FakeUi(), window)
		manager.start(url)

		manager.destroy()

		assertEquals(1, window.closed)
	}

	@Test
	fun saveDialogOnlyInTheWindow() {
		val manager = manager(UiMode.BROWSER, FakeUi(), FakeUi())
		manager.start(url)

		val failure = assertFailsWith<BadRequestException> { manager.chooseSaveFile("a.json") }

		assertEquals("只有应用窗口支持另存为", failure.message)
	}

	@Test
	fun browserUiOpensTheRecordedAddressOnStartAndShow() {
		val opened = mutableListOf<String>()
		val ui = BrowserUi { opened += it }

		ui.start(url)
		ui.show()

		assertEquals(listOf(url, url), opened)
	}

	@Test
	fun browserUiSwallowsLauncherFailures() {
		val ui = BrowserUi { error("boom") }
		ui.start(url)
		ui.show()
	}

	/** Runs [action] and returns the messages [UiManager] logged at WARN or above meanwhile. */
	private fun captureWarnings(action: () -> Unit): List<String> =
		captureLogs(action).filter { it.level.isGreaterOrEqual(Level.WARN) }.map { it.formattedMessage }

	/** Runs [action] and returns everything [UiManager] logged meanwhile. */
	private fun captureLogs(action: () -> Unit): List<ILoggingEvent> {
		val logger = LoggerFactory.getLogger(UiManager::class.java) as Logger
		val appender = ListAppender<ILoggingEvent>().apply { start() }
		logger.addAppender(appender)
		try {
			action()
		} finally {
			logger.detachAppender(appender)
		}
		return appender.list
	}
}
