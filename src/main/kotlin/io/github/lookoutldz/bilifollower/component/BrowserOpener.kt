package io.github.lookoutldz.bilifollower.component

import io.github.lookoutldz.bilifollower.config.AppProperties
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/** Opens a URL in the default browser. Throws on failure. */
fun interface UrlLauncher {
	fun open(url: String)
}

/**
 * Uses the platform's own opener: `open` on macOS, `rundll32` on Windows, `xdg-open` elsewhere. AWT's `Desktop` is
 * not an option because Spring Boot runs headless.
 */
@Component
class SystemUrlLauncher internal constructor(
	private val osName: String,
	private val processes: ProcessLauncher,
) : UrlLauncher {

	@Autowired
	constructor() : this(System.getProperty("os.name").orEmpty(), ProcessLauncher.SYSTEM)

	override fun open(url: String) {
		val os = osName.lowercase()
		val command = when {
			os.contains("mac") -> listOf("open", url)
			os.contains("windows") -> listOf("rundll32", "url.dll,FileProtocolHandler", url)
			else -> listOf("xdg-open", url)
		}
		val code = processes.start(command).waitFor()
		check(code == 0) { "${command.first()} exited with $code" }
	}
}

@Component
class BrowserOpener(private val properties: AppProperties, private val launcher: UrlLauncher) {

	private val log = LoggerFactory.getLogger(javaClass)

	@EventListener
	fun onReady(event: ApplicationReadyEvent) {
		val port = (event.applicationContext as? WebServerApplicationContext)?.webServer?.port ?: return
		open("http://localhost:$port/")
	}

	/** Opens [url] unless `bili-follower.open-browser` is off; a failure is logged, never thrown. */
	fun open(url: String) {
		if (!properties.openBrowser) return
		try {
			launcher.open(url)
		} catch (e: Exception) {
			log.warn("Could not open browser, open {} manually: {}", url, e.message)
		}
	}
}
