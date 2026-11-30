package io.github.lookoutldz.bilifollower.component

import io.github.lookoutldz.bilifollower.config.AppProperties
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.awt.Desktop
import java.awt.GraphicsEnvironment
import java.net.URI

/** Opens a URL in the default browser. Throws on failure. */
fun interface UrlLauncher {
	fun open(url: String)
}

@Component
class SystemUrlLauncher : UrlLauncher {
	override fun open(url: String) {
		if (System.getProperty("os.name").orEmpty().lowercase().contains("mac")) {
			val process = ProcessBuilder("open", url).redirectErrorStream(true).start()
			val code = process.waitFor()
			check(code == 0) { "open exited with $code" }
		} else if (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported() &&
			Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)
		) {
			Desktop.getDesktop().browse(URI(url))
		} else {
			error("no way to open a browser on this platform")
		}
	}
}

@Component
class BrowserOpener(private val properties: AppProperties, private val launcher: UrlLauncher) {

	private val log = LoggerFactory.getLogger(javaClass)

	@EventListener
	fun onReady(event: ApplicationReadyEvent) {
		if (!properties.openBrowser) return
		val port = (event.applicationContext as? WebServerApplicationContext)?.webServer?.port ?: return
		val url = "http://localhost:$port/"
		try {
			launcher.open(url)
		} catch (e: Exception) {
			log.warn("Could not open browser, open {} manually: {}", url, e.message)
		}
	}
}
