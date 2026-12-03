package io.github.lookoutldz.bilifollower.component.ui

import io.github.lookoutldz.bilifollower.config.AppProperties
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import org.junit.jupiter.api.Test
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import org.springframework.boot.SpringApplication
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.web.server.WebServer
import org.springframework.boot.web.server.context.ConfigurableWebServerApplicationContext
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class UiManagerTest {

	private val url = "http://localhost:9123/"

	/** A [Ui] that records what it was asked to do; [failOnStart] and [failOnClose] make those calls throw. */
	private class FakeUi(private val failOnStart: Boolean = false, private val failOnClose: Boolean = false) : Ui {
		val started = mutableListOf<String>()
		var shown = 0
		var closed = 0

		override fun start(url: String) {
			started += url
			if (failOnStart) error("no window")
		}

		override fun show() {
			shown++
		}

		override fun close() {
			closed++
			if (failOnClose) error("cannot close")
		}
	}

	private fun event(port: Int): ApplicationReadyEvent {
		val server = mock(WebServer::class.java)
		`when`(server.port).thenReturn(port)
		val context = mock(ConfigurableWebServerApplicationContext::class.java)
		`when`(context.webServer).thenReturn(server)
		return ApplicationReadyEvent(SpringApplication(), emptyArray(), context, Duration.ZERO)
	}

	private fun manager(mode: UiMode, browser: FakeUi, window: FakeUi, javafx: Boolean = true) =
		UiManager(AppProperties(ui = mode), { browser }, { window }, { javafx })

	@Test
	fun resolvesEveryMode() {
		assertEquals(UiKind.WINDOW, resolveUiKind(UiMode.AUTO, javafxAvailable = true))
		assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.AUTO, javafxAvailable = false))
		assertEquals(UiKind.WINDOW, resolveUiKind(UiMode.WINDOW, javafxAvailable = true))
		assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.WINDOW, javafxAvailable = false))
		assertEquals(UiKind.BROWSER, resolveUiKind(UiMode.BROWSER, javafxAvailable = true))
		assertEquals(UiKind.NONE, resolveUiKind(UiMode.NONE, javafxAvailable = true))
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
		val window = FakeUi(failOnStart = true)
		val manager = manager(UiMode.WINDOW, browser, window)

		manager.onReady(event(9123))

		assertEquals(listOf(url), browser.started)
		assertEquals(UiKind.BROWSER, manager.kind)
		assertEquals(1, window.closed)
	}

	@Test
	fun windowThatFailsToCloseStillFallsBackToBrowser() {
		val browser = FakeUi()
		val window = FakeUi(failOnStart = true, failOnClose = true)
		val manager = manager(UiMode.WINDOW, browser, window)

		manager.start(url)

		assertEquals(1, window.closed)
		assertEquals(listOf(url), browser.started)
		assertEquals(UiKind.BROWSER, manager.kind)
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
}
