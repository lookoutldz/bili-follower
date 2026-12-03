package io.github.lookoutldz.bilifollower.component.ui

import io.github.lookoutldz.bilifollower.component.UrlLauncher
import org.slf4j.LoggerFactory
import java.nio.file.Path

/** Where the user sees the app's page. */
interface Ui {

	/** Shows [url]. Throws when the interface cannot be started. */
	fun start(url: String)

	/** Brings the interface back in front of the user. */
	fun show()

	/** Asks the user where to save a file; `null` when cancelled. */
	fun chooseSaveFile(suggestedName: String): Path? =
		throw UnsupportedOperationException("Only the app window can show a save dialog")

	/** Ends the interface. Must not wait on a UI toolkit, which may be stuck or may never have started. */
	fun close() {}
}

/** Opens the page in the default browser; a failure is logged, never thrown. */
class BrowserUi(private val launcher: UrlLauncher) : Ui {

	private val log = LoggerFactory.getLogger(javaClass)
	private var url: String? = null

	override fun start(url: String) {
		this.url = url
		open(url)
	}

	override fun show() {
		url?.let(::open)
	}

	private fun open(url: String) {
		try {
			launcher.open(url)
		} catch (e: Exception) {
			log.warn("Could not open browser, open {} manually: {}", url, e.message)
		}
	}
}

/** Shows nothing, for `bili-follower.ui=none`. */
object NoUi : Ui {
	override fun start(url: String) {}
	override fun show() {}
}
