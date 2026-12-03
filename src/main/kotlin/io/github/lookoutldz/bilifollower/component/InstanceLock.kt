package io.github.lookoutldz.bilifollower.component

import io.github.lookoutldz.bilifollower.config.AppProperties
import io.github.lookoutldz.bilifollower.exception.AnotherInstanceRunningException
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * Keeps a second copy of the app off the same data directory, where it would share the database and the job queue.
 * Taken before the database opens (see `DataSourceConfig`) and released when the context closes; the operating
 * system drops it if the process dies. When the lock is taken, the running copy is asked to show its UI instead and
 * [AnotherInstanceRunningException] stops this startup.
 */
@Component
class InstanceLock(properties: AppProperties, notifier: RunningInstanceNotifier) : DisposableBean {

	private val log = LoggerFactory.getLogger(javaClass)
	private val urlFile: Path = properties.dataDir.resolve(URL_FILE)
	private val channel: FileChannel
	private val lock: FileLock

	init {
		Files.createDirectories(properties.dataDir)
		channel = FileChannel.open(
			properties.dataDir.resolve(LOCK_FILE), StandardOpenOption.CREATE, StandardOpenOption.WRITE,
		)
		lock = tryLock(channel) ?: run {
			channel.close()
			val url = runningUrl()
			url?.let { runCatching { notifier.show(it) }.onFailure { e -> log.warn("Could not notify {}: {}", it, e.message) } }
			throw AnotherInstanceRunningException(properties.dataDir, url)
		}
	}

	@EventListener
	fun onReady(event: ApplicationReadyEvent) {
		val port = (event.applicationContext as? WebServerApplicationContext)?.webServer?.port ?: return
		publish("http://localhost:$port/")
	}

	/** Records the page this copy serves, for a later launch to notify. */
	fun publish(url: String) {
		try {
			Files.writeString(urlFile, url)
		} catch (e: Exception) {
			log.warn("Could not record the running instance's address in {}", urlFile, e)
		}
	}

	override fun destroy() {
		Files.deleteIfExists(urlFile)
		lock.release()
		channel.close()
	}

	private fun runningUrl(): String? =
		runCatching { Files.readString(urlFile).trim() }.getOrNull()?.takeIf { it.startsWith("http://localhost:") }

	private fun tryLock(channel: FileChannel): FileLock? = try {
		channel.tryLock()
	} catch (_: OverlappingFileLockException) {
		null // held by another context in this JVM
	}

	private companion object {
		const val LOCK_FILE = "instance.lock"
		const val URL_FILE = "instance.url"
	}
}
