package io.github.lookoutldz.bilifollower.component.ui

import io.github.lookoutldz.bilifollower.component.UrlLauncher
import io.github.lookoutldz.bilifollower.config.AppProperties
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.nio.file.Path

/**
 * Picks the interface from `bili-follower.ui` and what the runtime has, starts it once the server is up, and falls
 * back to the browser when the app window cannot start.
 */
@Component
class UiManager internal constructor(
	private val properties: AppProperties,
	private val browser: () -> Ui,
	private val window: () -> Ui,
	private val javafxAvailable: () -> Boolean,
) : DisposableBean {

	@Autowired
	constructor(properties: AppProperties, launcher: UrlLauncher) : this(
		properties,
		browser = { BrowserUi(launcher) },
		window = { error("JavaFX window is not available") },
		javafxAvailable = { ModuleLayer.boot().findModule("javafx.web").isPresent },
	)

	private val log = LoggerFactory.getLogger(javaClass)
	private var ui: Ui = NoUi

	/** The interface in effect; the same as the setting unless the window fell back to the browser. */
	final var kind: UiKind = UiKind.NONE
		private set

	@EventListener
	fun onReady(event: ApplicationReadyEvent) {
		val port = (event.applicationContext as? WebServerApplicationContext)?.webServer?.port ?: return
		start("http://localhost:$port/")
	}

	fun start(url: String) {
		when (resolveUiKind(properties.ui, javafxAvailable())) {
			UiKind.NONE -> use(UiKind.NONE, NoUi)
			UiKind.BROWSER -> startBrowser(url)
			UiKind.WINDOW -> try {
				window().also { it.start(url) }.let { use(UiKind.WINDOW, it) }
			} catch (e: Exception) {
				log.warn("Could not open the app window, falling back to the browser", e)
				startBrowser(url)
			}
		}
	}

	/** Brings the interface back in front of the user. */
	fun show() = ui.show()

	/** Asks for a save location in the app window. */
	fun chooseSaveFile(suggestedName: String): Path? {
		if (kind != UiKind.WINDOW) throw BadRequestException("只有应用窗口支持另存为")
		return ui.chooseSaveFile(suggestedName)
	}

	override fun destroy() = ui.close()

	private fun startBrowser(url: String) {
		use(UiKind.BROWSER, browser().also { it.start(url) })
	}

	private fun use(kind: UiKind, ui: Ui) {
		this.kind = kind
		this.ui = ui
	}
}
