package io.github.lookoutldz.bilifollower.component.ui.jcef

import io.github.lookoutldz.bilifollower.component.UrlLauncher
import io.github.lookoutldz.bilifollower.component.ui.CloseGuard
import io.github.lookoutldz.bilifollower.component.ui.Ui
import io.github.lookoutldz.bilifollower.component.ui.fitWindowSize
import me.friwi.jcefmaven.CefAppBuilder
import me.friwi.jcefmaven.MavenCefAppHandlerAdapter
import org.cef.CefApp
import org.slf4j.LoggerFactory
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.swing.JFrame
import javax.swing.SwingUtilities
import javax.swing.WindowConstants

/**
 * The app window: a Swing frame around a Chromium (JCEF) browser that shows this app's page. Chromium comes from
 * [bundleDir], the bundle the native package ships; it is never downloaded. Closing the window quits the app, after
 * asking while a job is active.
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

	/**
	 * Starts Chromium and waits until the window is on screen, at most [START_TIMEOUT_SECONDS]. Chromium starts on its
	 * own thread, so one that hangs while initialising only costs the timeout.
	 */
	override fun start(url: String) {
		// Completed once the window is up, or by the timeout; whichever comes first wins, so a window that is only
		// ready after the timeout closes itself instead of showing up next to the browser the caller falls back to.
		val shown = CompletableFuture<Unit>().orTimeout(START_TIMEOUT_SECONDS, TimeUnit.SECONDS)
		Thread.ofPlatform().daemon().name("jcef-startup").start {
			try {
				val started = startChromium()
				app = started
				SwingUtilities.invokeAndWait {
					val created = createFrame(started, url)
					if (shown.complete(Unit)) frame = created else created.dispose()
				}
			} catch (e: Throwable) {
				// Missing native libraries surface as errors; report them like any other start failure.
				shown.completeExceptionally(IllegalStateException("Chromium (JCEF) could not start", e))
			}
		}
		try {
			shown.get()
		} catch (e: ExecutionException) {
			throw e.cause ?: e
		}
	}

	override fun show() {
		SwingUtilities.invokeLater {
			frame?.apply {
				isVisible = true
				toFront()
			}
		}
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
		cefSettings.root_cache_path = dataDir.resolve("jcef").toAbsolutePath().toString()
		cefSettings.cache_path = dataDir.resolve("jcef").resolve("default").toAbsolutePath().toString()
		// jcefmaven's own handler setter; CefApp.addAppHandler breaks on macOS.
		setAppHandler(object : MavenCefAppHandlerAdapter() {})
	}.build()

	/** Runs on the Swing event thread. */
	private fun createFrame(app: CefApp, url: String): JFrame {
		val browser = app.createClient().createBrowser(url, false, false)
		val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
		val size = fitWindowSize(screen.width.toDouble(), screen.height.toDouble())
		return JFrame("bili-follower").apply {
			JcefWindow::class.java.getResourceAsStream(ICON)?.use { iconImage = ImageIO.read(it) }
			defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
			addWindowListener(object : WindowAdapter() {
				override fun windowClosing(e: WindowEvent) {
					if (closeGuard.requestClose { true }) isVisible = false
				}
			})
			contentPane.add(browser.uiComponent, BorderLayout.CENTER)
			minimumSize = Dimension(size.minWidth.toInt(), size.minHeight.toInt())
			setSize(size.width.toInt(), size.height.toInt())
			setLocationRelativeTo(null)
			isVisible = true
		}
	}

	private companion object {
		const val ICON = "/desktop/icon.png"
		const val START_TIMEOUT_SECONDS = 30L
	}
}
