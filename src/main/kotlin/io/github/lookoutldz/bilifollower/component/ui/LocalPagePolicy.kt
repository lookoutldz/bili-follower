package io.github.lookoutldz.bilifollower.component.ui

import java.net.URI

/** Tells which pages may stay inside the app window: this app's own pages on [port], and the blank page. */
class LocalPagePolicy(private val port: Int) {

	fun isLocal(url: String): Boolean {
		if (url == "about:blank") return true
		val uri = runCatching { URI(url) }.getOrNull() ?: return false
		return uri.scheme.equals("http", ignoreCase = true) &&
			uri.userInfo == null &&
			uri.port == port &&
			uri.host?.lowercase() in LOCAL_HOSTS
	}

	private companion object {
		val LOCAL_HOSTS = setOf("localhost", "127.0.0.1")
	}
}
