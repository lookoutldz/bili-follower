package io.github.lookoutldz.bilifollower.component.ui.jcef

import io.github.lookoutldz.bilifollower.component.ui.LocalPagePolicy

/**
 * Keeps the window on this app's own pages: any other address, new windows included, goes to [openExternal]. Free of
 * CEF types so it can be tested without Chromium.
 */
class JcefNavigation(
	private val policy: LocalPagePolicy,
	private val openExternal: (String) -> Unit,
) {

	/** Whether the window may load [url]; any other address is handed to [openExternal] instead. */
	fun allowNavigation(url: String): Boolean {
		if (policy.isLocal(url)) return true
		openExternal(url)
		return false
	}

	/**
	 * Handles a request for a new window, which is never opened: only an address of another site goes anywhere. A
	 * `window.open()` without an address arrives as a blank [url] and is dropped.
	 */
	fun handlePopup(url: String) {
		if (url.isNotBlank() && !policy.isLocal(url)) openExternal(url)
	}
}
