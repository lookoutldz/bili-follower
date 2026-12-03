package io.github.lookoutldz.bilifollower.component.ui.javafx

import io.github.lookoutldz.bilifollower.component.UrlLauncher
import io.github.lookoutldz.bilifollower.component.ui.CloseGuard
import io.github.lookoutldz.bilifollower.component.ui.LocalPagePolicy
import io.github.lookoutldz.bilifollower.component.ui.Ui
import io.github.lookoutldz.bilifollower.component.ui.fitWindowSize
import javafx.application.Platform
import javafx.scene.Scene
import javafx.scene.control.Alert
import javafx.scene.control.ButtonBar
import javafx.scene.control.ButtonType
import javafx.scene.image.Image
import javafx.scene.web.WebEngine
import javafx.scene.web.WebView
import javafx.stage.FileChooser
import javafx.stage.Screen
import javafx.stage.Stage
import javafx.util.Callback
import org.slf4j.LoggerFactory
import java.net.URI
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * The app window: a JavaFX stage whose WebView shows only this app's own pages; any other address opens in the
 * system browser. Closing the window quits the app, after asking while a job is active.
 *
 * Only loaded once JavaFX is known to be in the runtime, so nothing outside this package refers to JavaFX.
 */
class JavaFxWindow(
	private val dataDir: Path,
	private val launcher: UrlLauncher,
	private val closeGuard: CloseGuard,
) : Ui {

	private val log = LoggerFactory.getLogger(javaClass)

	/** Touched only on the FX thread. */
	private var stage: Stage? = null

	/** Whether the quit confirmation is open; touched only on the FX thread. */
	private var confirmingClose = false

	/**
	 * Whether the JavaFX toolkit is up, i.e. the startup action ran on the FX thread. Until then there is no FX thread
	 * to shut down, and [Platform.exit] would wait for one forever.
	 */
	@Volatile
	private var toolkitStarted = false

	/**
	 * Starts JavaFX (once per process) and waits until the window is on screen, at most [START_TIMEOUT_SECONDS].
	 *
	 * JavaFX starts on its own thread, so a toolkit that hangs while initialising only costs the timeout.
	 */
	override fun start(url: String) {
		val policy = LocalPagePolicy(URI(url).port)
		// Completed by the FX thread once the window is up, or by the timeout. Whichever comes first wins, which makes
		// it the cancelled flag too: a window created after the timeout closes itself instead of showing up next to
		// the browser the caller falls back to.
		val shown = CompletableFuture<Unit>().orTimeout(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)
		Thread.ofPlatform().daemon().name("javafx-startup").start {
			try {
				Platform.startup { openWindow(url, policy, shown) }
			} catch (e: Throwable) {
				// Missing native libraries surface as errors; report them like any other start failure.
				shown.completeExceptionally(IllegalStateException("JavaFX could not start", e))
			}
		}
		try {
			shown.get()
		} catch (e: ExecutionException) {
			throw e.cause ?: e
		}
	}

	/** Runs on the FX thread as the toolkit's startup action. */
	private fun openWindow(url: String, policy: LocalPagePolicy, shown: CompletableFuture<Unit>) {
		toolkitStarted = true
		Platform.setImplicitExit(false)
		if (shown.isDone) {
			// The caller has already given up on the window; nothing else will shut JavaFX down.
			Platform.exit()
			return
		}
		try {
			val created = createStage(url, policy)
			if (shown.complete(Unit)) stage = created else created.close()
		} catch (e: Throwable) {
			shown.completeExceptionally(e)
		}
	}

	override fun show() {
		Platform.runLater {
			stage?.apply {
				isIconified = false
				show()
				toFront()
				// Briefly staying on top is the most JavaFX can do against focus-stealing prevention.
				isAlwaysOnTop = true
				isAlwaysOnTop = false
			}
		}
	}

	override fun chooseSaveFile(suggestedName: String): Path? = onFxThread {
		FileChooser().apply {
			title = "导出关注列表"
			initialFileName = suggestedName
			extensionFilters += FileChooser.ExtensionFilter("JSON (*.json)", "*.json")
		}.showSaveDialog(stage)?.toPath()
	}

	/**
	 * Shuts JavaFX down without waiting for it: [Platform.exit] blocks until the FX thread has run its exit task, and
	 * a toolkit that is stuck would hold up the caller (the app's shutdown) forever. Does nothing when JavaFX never
	 * started.
	 */
	override fun close() {
		if (!toolkitStarted) return
		Thread.ofPlatform().daemon().name("javafx-exit").start { Platform.exit() }
	}

	private fun createStage(url: String, policy: LocalPagePolicy): Stage {
		val view = WebView()
		val engine = view.engine
		// Keeps the page's localStorage (theme and the like) across starts.
		engine.userDataDirectory = dataDir.resolve("webview").toFile()
		keepExternalPagesOut(engine, url, policy)
		val screen = Screen.getPrimary().visualBounds
		val size = fitWindowSize(screen.width, screen.height)
		return Stage().apply {
			title = "bili-follower"
			JavaFxWindow::class.java.getResourceAsStream(ICON)?.use { icons += Image(it) }
			scene = Scene(view, size.width, size.height)
			minWidth = size.minWidth
			minHeight = size.minHeight
			setOnCloseRequest { event ->
				event.consume()
				requestClose(this)
			}
			centerOnScreen()
			show()
			engine.load(url)
		}
	}

	/** Sends links to other sites, new windows included, to the system browser and keeps the window on its page. */
	private fun keepExternalPagesOut(engine: WebEngine, startUrl: String, policy: LocalPagePolicy) {
		var lastLocal = startUrl
		engine.locationProperty().addListener { _, _, location ->
			when {
				location.isNullOrEmpty() -> {}
				policy.isLocal(location) -> lastLocal = location
				else -> {
					openInBrowser(location)
					val back = lastLocal
					Platform.runLater { engine.load(back) }
				}
			}
		}
		engine.createPopupHandler = Callback {
			// A throwaway engine for the new window: its first real address goes to the browser, then it stops loading.
			WebEngine().apply {
				var handled = false
				locationProperty().addListener { _, _, location ->
					if (!handled && !location.isNullOrEmpty() && location != "about:blank") {
						handled = true
						openInBrowser(location)
						Platform.runLater {
							loadWorker.cancel()
							load(null)
						}
					}
				}
			}
		}
	}

	private fun openInBrowser(url: String) {
		Thread.ofVirtual().name("open-in-browser").start {
			try {
				launcher.open(url)
			} catch (e: Exception) {
				log.warn("Could not open {} in the browser: {}", url, e.message)
			}
		}
	}

	private fun requestClose(stage: Stage) {
		if (confirmingClose) return
		confirmingClose = true
		try {
			// The app takes a moment to shut down; hiding the window right away shows the close was accepted.
			if (closeGuard.requestClose { confirmQuit(stage) }) stage.hide()
		} catch (e: Exception) {
			log.error("Could not handle closing the window", e)
		} finally {
			confirmingClose = false
		}
	}

	/** Runs on the FX thread, inside the close request. */
	private fun confirmQuit(owner: Stage): Boolean {
		val quit = ButtonType("退出", ButtonBar.ButtonData.OK_DONE)
		val cancel = ButtonType("取消", ButtonBar.ButtonData.CANCEL_CLOSE)
		val alert = Alert(Alert.AlertType.CONFIRMATION, "有任务正在运行。退出后任务会暂停，下次打开应用时继续。", quit, cancel).apply {
			initOwner(owner)
			title = "退出 bili-follower"
			headerText = null
		}
		return alert.showAndWait().orElse(null) == quit
	}

	/** Runs [action] on the FX thread and waits for its result; runs it directly when already there. */
	private fun <T> onFxThread(action: () -> T): T {
		if (Platform.isFxApplicationThread()) return action()
		val result = CompletableFuture<T>()
		Platform.runLater {
			try {
				result.complete(action())
			} catch (e: Throwable) {
				result.completeExceptionally(e)
			}
		}
		try {
			return result.get()
		} catch (e: ExecutionException) {
			throw e.cause ?: e
		}
	}

	private companion object {
		const val ICON = "/desktop/icon.png"
		const val START_TIMEOUT_SECONDS = 30L
	}
}
