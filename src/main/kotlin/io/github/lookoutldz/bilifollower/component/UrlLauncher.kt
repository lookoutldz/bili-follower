package io.github.lookoutldz.bilifollower.component

import org.springframework.beans.factory.annotation.Autowired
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
