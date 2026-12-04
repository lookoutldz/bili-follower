package io.github.lookoutldz.bilifollower.component.ui.jcef

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FocusLoopGuardTest {

	@Test
	fun cancelsFocusRequestedWhileHandlingGotFocus() {
		val frames = sequenceOf(
			"org.cef.browser.CefBrowser_N" to "setFocus",
			"org.cef.CefClient" to "onGotFocus",
		)
		assertTrue(FocusLoopGuard.isRepeatedFocus(frames))
	}

	@Test
	fun allowsOtherFocusRequests() {
		val frames = sequenceOf(
			"org.cef.browser.CefBrowser_N" to "setFocus",
			"org.cef.browser.CefBrowserWr\$2" to "focusGained",
			"org.cef.CefClient" to "onTakeFocus",
		)
		assertFalse(FocusLoopGuard.isRepeatedFocus(frames))
	}
}
