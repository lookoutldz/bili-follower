package io.github.lookoutldz.bilifollower.component.ui.jcef

import org.cef.browser.CefBrowser
import org.cef.handler.CefFocusHandler
import org.cef.handler.CefFocusHandlerAdapter

/**
 * Breaks a focus loop on macOS: JCEF's `CefClient.onGotFocus` calls `browser.setFocus(true)`, and Chromium answers
 * that with another "got focus", recursing until the main thread's stack runs out. Every native call into Java then
 * fails, and with a Chinese input method active AppKit turns the failure into a crash.
 *
 * Chromium asks [onSetFocus] before it moves focus; a request made while handling "got focus" is cancelled, since the
 * browser has focus already.
 */
object FocusLoopGuard : CefFocusHandlerAdapter() {

	override fun onSetFocus(browser: CefBrowser?, source: CefFocusHandler.FocusSource?): Boolean =
		StackWalker.getInstance().walk { frames ->
			isRepeatedFocus(frames.map { it.className to it.methodName }.iterator().asSequence())
		}

	/** Whether [frames] (innermost first, as class and method names) run inside JCEF's own "got focus" handling. */
	fun isRepeatedFocus(frames: Sequence<Pair<String, String>>): Boolean =
		frames.any { (className, methodName) -> className == "org.cef.CefClient" && methodName == "onGotFocus" }
}
