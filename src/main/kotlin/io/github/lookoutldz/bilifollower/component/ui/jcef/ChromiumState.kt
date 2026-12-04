package io.github.lookoutldz.bilifollower.component.ui.jcef

import org.cef.CefApp.CefAppState

/**
 * Fails when Chromium reports that it could not initialise: JCEF only records that in the state and still hands out a
 * client and a browser, which would show an empty window instead of falling back to the browser.
 */
internal fun checkChromiumStarted(state: CefAppState) {
	check(state != CefAppState.INITIALIZATION_FAILED) { "Chromium (JCEF) could not initialise" }
}
