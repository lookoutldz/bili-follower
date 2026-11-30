package io.github.lookoutldz.bilifollower.component

import io.github.lookoutldz.bilifollower.config.AppProperties
import org.junit.jupiter.api.Test
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.web.server.WebServer
import org.springframework.boot.web.server.context.ConfigurableWebServerApplicationContext
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BrowserOpenerTest {

	private fun event(port: Int): ApplicationReadyEvent {
		val server = mock(WebServer::class.java)
		`when`(server.port).thenReturn(port)
		val context = mock(
			ConfigurableWebServerApplicationContext::class.java,
		)
		`when`(context.webServer).thenReturn(server)
		return ApplicationReadyEvent(
			org.springframework.boot.SpringApplication(), emptyArray(),
			context, Duration.ZERO,
		)
	}

	@Test
	fun opensActualPortUrl() {
		val opened = mutableListOf<String>()
		BrowserOpener(AppProperties(openBrowser = true)) { opened += it }.onReady(event(9123))
		assertEquals(listOf("http://localhost:9123/"), opened)
	}

	@Test
	fun doesNothingWhenDisabled() {
		val opened = mutableListOf<String>()
		BrowserOpener(AppProperties(openBrowser = false)) { opened += it }.onReady(event(9123))
		assertTrue(opened.isEmpty())
	}

	@Test
	fun launcherFailureDoesNotPropagate() {
		BrowserOpener(AppProperties(openBrowser = true)) { error("boom") }.onReady(event(9123))
	}
}
