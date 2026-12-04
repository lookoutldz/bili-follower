package io.github.lookoutldz.bilifollower.component.ui.jcef

import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * Starts an engine on a thread of its own, then creates its window through [onUiThread], and waits for both at most
 * [timeout]. The window is shown only if the caller is still waiting; whatever is ready after the caller gave up, or
 * is left over when the window cannot be created, goes to [discard] (the window is null when none was created), so a
 * late or half-finished start never shows up or keeps running next to the fallback.
 *
 * Returns the engine and the shown window. Throws [java.util.concurrent.TimeoutException] when the timeout passes
 * first, and an [IllegalStateException] carrying the cause when either step fails.
 */
internal fun <E : Any, W : Any> startWithin(
	timeout: Duration,
	startEngine: () -> E,
	onUiThread: (() -> Unit) -> Unit,
	createWindow: (E) -> W,
	showWindow: (E, W) -> Unit,
	discard: (E, W?) -> Unit,
): Pair<E, W> {
	// Completed once the window is up, or by the timeout; whichever comes first wins.
	val result = CompletableFuture<Pair<E, W>>().orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
	Thread.ofPlatform().daemon().name("window-startup").start {
		val engine = try {
			startEngine()
		} catch (e: Throwable) {
			result.completeExceptionally(IllegalStateException("The window's engine could not start", e))
			return@start
		}
		var window: W? = null
		var kept = false
		try {
			onUiThread {
				if (result.isDone) return@onUiThread
				val created = createWindow(engine)
				window = created
				if (result.complete(engine to created)) {
					kept = true
					showWindow(engine, created)
				}
			}
		} catch (e: Throwable) {
			result.completeExceptionally(IllegalStateException("The window could not open", e))
		}
		if (!kept) discard(engine, window)
	}
	try {
		return result.get()
	} catch (e: ExecutionException) {
		throw e.cause ?: e
	}
}
