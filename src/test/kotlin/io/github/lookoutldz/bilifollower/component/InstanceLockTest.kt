package io.github.lookoutldz.bilifollower.component

import io.github.lookoutldz.bilifollower.config.AppProperties
import io.github.lookoutldz.bilifollower.exception.AnotherInstanceRunningException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InstanceLockTest {

	private val opened = mutableListOf<String>()

	private fun lock(dir: Path, openBrowser: Boolean = true): InstanceLock {
		val properties = AppProperties(dataDir = dir, openBrowser = openBrowser)
		return InstanceLock(properties, BrowserOpener(properties) { opened += it })
	}

	@Test
	fun secondCopyOpensTheRunningPageAndStops(@TempDir dir: Path) {
		val first = lock(dir)
		first.publish("http://localhost:9123/")

		val failure = assertFailsWith<AnotherInstanceRunningException> { lock(dir) }

		assertEquals("http://localhost:9123/", failure.url)
		assertEquals(listOf("http://localhost:9123/"), opened)
		first.destroy()
	}

	@Test
	fun secondCopyBeforeTheFirstIsReadyOpensNothing(@TempDir dir: Path) {
		val first = lock(dir)

		val failure = assertFailsWith<AnotherInstanceRunningException> { lock(dir) }

		assertNull(failure.url)
		assertTrue(opened.isEmpty())
		first.destroy()
	}

	@Test
	fun secondCopyRespectsOpenBrowserSetting(@TempDir dir: Path) {
		val first = lock(dir)
		first.publish("http://localhost:9123/")

		assertFailsWith<AnotherInstanceRunningException> { lock(dir, openBrowser = false) }

		assertTrue(opened.isEmpty())
		first.destroy()
	}

	@Test
	fun releasedLockCanBeTakenAgainWithoutTheOldAddress(@TempDir dir: Path) {
		val first = lock(dir)
		first.publish("http://localhost:9123/")
		first.destroy()

		val second = lock(dir)

		assertTrue(Files.notExists(dir.resolve("instance.url")))
		second.destroy()
	}

	@Test
	fun lockHeldByAnotherProcessIsDetected(@TempDir dir: Path) {
		Files.writeString(dir.resolve("instance.url"), "http://localhost:9123/")
		val holder = startLockHolder(dir.resolve("instance.lock"))
		try {
			val failure = assertFailsWith<AnotherInstanceRunningException> { lock(dir) }
			assertEquals("http://localhost:9123/", failure.url)
		} finally {
			holder.destroy()
			holder.waitFor(10, TimeUnit.SECONDS)
		}

		lock(dir).destroy() // free again once that process is gone
	}

	/** Starts a JVM running [LockHolder] and waits until it reports that it holds the lock. */
	private fun startLockHolder(lockFile: Path): Process {
		val java = ProcessHandle.current().info().command().orElseThrow()
		val process = ProcessBuilder(
			java, "-cp", System.getProperty("java.class.path"), LockHolder::class.java.name, lockFile.toString(),
		).redirectErrorStream(true).start()
		val line = process.inputReader().readLine()
		check(line == LockHolder.READY) { "lock holder did not start: $line" }
		return process
	}
}

/** Separate process for [InstanceLockTest]: locks the file given as the argument and waits to be killed. */
object LockHolder {
	const val READY = "locked"

	@JvmStatic
	fun main(args: Array<String>) {
		val channel = FileChannel.open(Path.of(args[0]), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
		channel.lock()
		println(READY)
		System.out.flush()
		Thread.sleep(Long.MAX_VALUE)
	}
}
