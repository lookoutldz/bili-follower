package io.github.lookoutldz.bilifollower.component.ui.jcef

import io.github.lookoutldz.bilifollower.component.UrlLauncher
import io.github.lookoutldz.bilifollower.component.ui.CloseGuard
import io.github.lookoutldz.bilifollower.component.ui.LocalPagePolicy
import io.github.lookoutldz.bilifollower.component.ui.Ui
import io.github.lookoutldz.bilifollower.component.ui.fitWindowSize
import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter
import org.cef.CefApp
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.network.CefRequest
import org.slf4j.LoggerFactory
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import javax.swing.JFrame
import javax.swing.JOptionPane
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.WindowConstants
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * The app window: a Swing frame around a Chromium (JCEF) browser that shows only this app's own pages; any other
 * address opens in the system browser. Chromium comes from [bundleDir], the bundle the native package ships; it is
 * never downloaded. Closing the window quits the app, after asking while a job is active.
 *
 * Only loaded once the bundle is known to be complete, so nothing outside this package refers to JCEF.
 */
class JcefWindow(
	private val bundleDir: Path,
	private val dataDir: Path,
	private val launcher: UrlLauncher,
	private val closeGuard: CloseGuard,
) : Ui {

	private val log = LoggerFactory.getLogger(javaClass)

	/** Set once Chromium is up; read by [close] from any thread. */
	@Volatile
	private var app: CefApp? = null

	/** Touched only on the Swing event thread. */
	private var frame: JFrame? = null

	/** Whether the quit confirmation is open; touched only on the Swing event thread. */
	private var confirmingClose = false

	/**
	 * Starts Chromium and waits until the window is on screen, at most [START_TIMEOUT]. Chromium starts on its own
	 * thread, so one that hangs while initialising only costs the timeout; one that comes up later, or whose window
	 * cannot open, is shut down again instead of running next to the browser the caller falls back to.
	 */
	override fun start(url: String) {
		val navigation = JcefNavigation(LocalPagePolicy(URI(url).port), ::openInBrowser)
		startWithin(
			timeout = START_TIMEOUT,
			startEngine = ::startChromium,
			onUiThread = { SwingUtilities.invokeAndWait(it) },
			createWindow = { createFrame(it, url, navigation) },
			showWindow = { started, created ->
				// Set on the event thread before the window shows, so the app menu's Quit always finds it.
				app = started
				frame = created
				created.isVisible = true
			},
			discard = ::discard,
		)
	}

	override fun show() {
		SwingUtilities.invokeLater {
			frame?.apply {
				extendedState = extendedState and Frame.ICONIFIED.inv()
				isVisible = true
				toFront()
				// Briefly staying on top is the most Swing can do against focus-stealing prevention.
				isAlwaysOnTop = true
				isAlwaysOnTop = false
			}
		}
	}

	/**
	 * A Swing save dialog: AWT's native `FileDialog` never appears on macOS while Chromium is running. Unlike a native
	 * dialog it neither adds the extension nor asks before replacing a file, so both happen here.
	 */
	override fun chooseSaveFile(suggestedName: String): Path? = onEventThread {
		val chooser = JFileChooser().apply {
			dialogTitle = SAVE_TITLE
			fileFilter = FileNameExtensionFilter("JSON (*.json)", "json")
			isAcceptAllFileFilterUsed = false
			selectedFile = File(suggestedName)
		}
		while (chooser.showSaveDialog(frame) == JFileChooser.APPROVE_OPTION) {
			val target = withJsonExtension(chooser.selectedFile.toPath())
			if (!Files.exists(target) || confirmReplace(target)) return@onEventThread target
		}
		null
	}

	/**
	 * Shuts Chromium down without waiting for it: a Chromium that is stuck, or still starting, must not hold up the
	 * app's shutdown. Does nothing when it never started.
	 */
	override fun close() {
		val started = app ?: return
		Thread.ofPlatform().daemon().name("jcef-exit").start {
			try {
				SwingUtilities.invokeAndWait { frame?.dispose() }
				started.dispose()
			} catch (e: Exception) {
				log.warn("Could not shut Chromium down cleanly", e)
			}
		}
	}

	/** Runs on the startup thread; blocks until Chromium is initialised. */
	private fun startChromium(): CefApp = CefAppBuilder().apply {
		setInstallDir(bundleDir.toFile())
		// The package ships a finished install: never check it against, or fetch it from, the network.
		setSkipInstallation(true)
		setMirrors(emptyList())
		cefSettings.windowless_rendering_enabled = false
		// Keeps the page's localStorage (theme and the like) across starts.
		cefSettings.root_cache_path = dataDir.resolve("jcef").toAbsolutePath().toString()
		cefSettings.cache_path = dataDir.resolve("jcef").resolve("default").toAbsolutePath().toString()
		// jcefmaven's own handler setter; CefApp.addAppHandler breaks on macOS.
		setAppHandler(object : MavenCefAppHandlerAdapter() {
			// The app menu's Quit (Cmd+Q on macOS) reaches JCEF before AWT, and JCEF shuts Chromium down unless this
			// returns true. Called on the Swing event thread; the app quits through the close guard instead. Without a
			// window there is nothing to keep, so Chromium may go.
			override fun onBeforeTerminate(): Boolean {
				val window = frame ?: return false
				requestClose(window)
				return true
			}
		})
	}.build()

	/** Runs on the Swing event thread. */
	private fun createFrame(app: CefApp, url: String, navigation: JcefNavigation): JFrame {
		// Dialogs in the platform's own style rather than Swing's.
		runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
			.onFailure { log.debug("Keeping Swing's default look and feel", it) }
		val client = app.createClient()
		checkChromiumStarted(CefApp.getState())
		client.addFocusHandler(FocusLoopGuard)
		if (System.getProperty("os.name").startsWith("Mac")) client.addKeyboardHandler(MacEditShortcuts)
		client.addRequestHandler(object : CefRequestHandlerAdapter() {
			override fun onBeforeBrowse(
				browser: CefBrowser?,
				frame: CefFrame?,
				request: CefRequest,
				userGesture: Boolean,
				isRedirect: Boolean,
			): Boolean = request.url?.let { !navigation.allowNavigation(it) } ?: false
		})
		client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
			override fun onBeforePopup(browser: CefBrowser?, frame: CefFrame?, targetUrl: String?, targetFrameName: String?): Boolean {
				navigation.handlePopup(targetUrl.orEmpty())
				return true
			}
		})
		val browser = client.createBrowser(url, false, false)
		val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
		val size = fitWindowSize(screen.width.toDouble(), screen.height.toDouble())
		return JFrame("bili-follower").apply {
			JcefWindow::class.java.getResourceAsStream(ICON)?.use { iconImage = ImageIO.read(it) }
			defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
			addWindowListener(object : WindowAdapter() {
				override fun windowClosing(e: WindowEvent) = requestClose(this@apply)
			})
			contentPane.add(browser.uiComponent, BorderLayout.CENTER)
			minimumSize = Dimension(size.minWidth.toInt(), size.minHeight.toInt())
			setSize(size.width.toInt(), size.height.toInt())
			setLocationRelativeTo(null)
		}
	}

	/**
	 * Shuts down a Chromium, and its window when there is one, that [start] no longer hands over: it came up after the
	 * timeout or its window could not open. Runs on the startup thread.
	 */
	private fun discard(started: CefApp, window: JFrame?) {
		try {
			SwingUtilities.invokeAndWait { window?.dispose() }
			started.dispose()
		} catch (e: Exception) {
			log.warn("Could not shut down a Chromium that started too late or without a window", e)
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

	/** Runs on the Swing event thread. */
	private fun requestClose(frame: JFrame) {
		if (confirmingClose) return
		confirmingClose = true
		try {
			// The app takes a moment to shut down; hiding the window right away shows the close was accepted.
			if (closeGuard.requestClose { confirmQuit(frame) }) frame.isVisible = false
		} catch (e: Exception) {
			log.error("Could not handle closing the window", e)
		} finally {
			confirmingClose = false
		}
	}

	/** Runs on the Swing event thread, inside the close request. */
	private fun confirmQuit(owner: JFrame): Boolean {
		val options = arrayOf("退出", "取消")
		val choice = JOptionPane.showOptionDialog(
			owner,
			"有任务正在运行。退出后任务会暂停，下次打开应用时继续。",
			"退出 bili-follower",
			JOptionPane.DEFAULT_OPTION,
			JOptionPane.QUESTION_MESSAGE,
			null,
			options,
			options[1],
		)
		return choice == 0
	}

	/** Runs on the Swing event thread, inside the save dialog. */
	private fun confirmReplace(target: Path): Boolean {
		val options = arrayOf("替换", "取消")
		val choice = JOptionPane.showOptionDialog(
			frame,
			"「${target.fileName}」已存在，要替换它吗？",
			SAVE_TITLE,
			JOptionPane.DEFAULT_OPTION,
			JOptionPane.WARNING_MESSAGE,
			null,
			options,
			options[1],
		)
		return choice == 0
	}

	/** Runs [action] on the Swing event thread and waits for its result; runs it directly when already there. */
	private fun <T> onEventThread(action: () -> T): T {
		if (SwingUtilities.isEventDispatchThread()) return action()
		val result = CompletableFuture<T>()
		SwingUtilities.invokeLater {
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
		const val SAVE_TITLE = "导出关注列表"
		val START_TIMEOUT: Duration = Duration.ofSeconds(30)
	}
}
