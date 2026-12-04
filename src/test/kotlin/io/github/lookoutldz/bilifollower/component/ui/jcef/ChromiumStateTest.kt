package io.github.lookoutldz.bilifollower.component.ui.jcef

import org.cef.CefApp.CefAppState
import org.junit.jupiter.api.Test
import kotlin.test.assertFailsWith

class ChromiumStateTest {

	@Test
	fun failedInitialisationIsAStartFailure() {
		assertFailsWith<IllegalStateException> { checkChromiumStarted(CefAppState.INITIALIZATION_FAILED) }
	}

	@Test
	fun initialisedOrStillInitialisingIsFine() {
		checkChromiumStarted(CefAppState.INITIALIZED)
		checkChromiumStarted(CefAppState.INITIALIZING)
	}
}
