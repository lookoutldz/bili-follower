package io.github.lookoutldz.bilifollower.component.ui

import io.github.lookoutldz.bilifollower.component.UrlLauncher
import io.github.lookoutldz.bilifollower.component.ui.jcef.JcefWindow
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
	private val windowAvailable: () -> Boolean,
) : DisposableBean {

	@Autowired
	constructor(properties: AppProperties, launcher: UrlLauncher, closeGuard: CloseGuard) : this(
		properties,
		browser = { BrowserUi(launcher) },
		// JcefWindow (and with it JCEF) is only loaded when this runs, i.e. when the JCEF bundle is complete.
		window = { JcefWindow(requireNotNull(properties.jcefDir), properties.dataDir, launcher, closeGuard) },
		windowAvailable = { JcefBundle.isComplete(properties.jcefDir) },
	)

	private val log = LoggerFactory.getLogger(javaClass)

	@Volatile
	private var ui: Ui = NoUi

	/** The interface in effect; the same as the setting unless the window fell back to the browser. */
	@Volatile
	final var kind: UiKind = UiKind.NONE
		private set

	@EventListener
	fun onReady(event: ApplicationReadyEvent) {
		val port = (event.applicationContext as? WebServerApplicationContext)?.webServer?.port ?: return
		start("http://localhost:$port/")
	}

	fun start(url: String) {
		val available = windowAvailable()
		if (properties.ui == UiMode.WINDOW && !available) {
			log.warn("bili-follower.ui=window, but this runtime has no complete JCEF bundle; opening the browser instead")
		}
		when (resolveUiKind(properties.ui, available)) {
			UiKind.NONE -> use(UiKind.NONE, NoUi)
			UiKind.BROWSER -> startBrowser(url)
			UiKind.WINDOW -> startWindow(url)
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

	private fun startWindow(url: String) {
		var created: Ui? = null
		try {
			created = window()
			created.start(url)
			use(UiKind.WINDOW, created)
			log.info("App window opened")
		} catch (e: Throwable) {
			// Missing native libraries or JCEF classes surface as errors; only a broken JVM is not worth a fallback.
			if (e is VirtualMachineError) throw e
			log.warn("Could not open the app window, falling back to the browser", e)
			created?.let(::closeInBackground)
			startBrowser(url)
		}
	}

	/**
	 * Closes a window that failed to start without waiting for it: a half-started window may still hold Chromium, and
	 * shutting that down can hang when it never came up.
	 */
	private fun closeInBackground(failed: Ui) {
		Thread.ofPlatform().daemon().name("close-failed-window").start {
			try {
				failed.close()
			} catch (e: Throwable) {
				log.warn("Could not close the app window that failed to start", e)
				if (e is VirtualMachineError) throw e
			}
		}
	}

	private fun startBrowser(url: String) {
		use(UiKind.BROWSER, browser().also { it.start(url) })
	}

	private fun use(kind: UiKind, ui: Ui) {
		// The interface first, so a thread that sees the new kind also sees its interface.
		this.ui = ui
		this.kind = kind
	}
}
