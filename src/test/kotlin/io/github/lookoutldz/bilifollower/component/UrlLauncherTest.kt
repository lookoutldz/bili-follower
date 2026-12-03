package io.github.lookoutldz.bilifollower.component

import org.junit.jupiter.api.Test
import java.io.InputStream
import java.io.OutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class UrlLauncherTest {

	private fun commandFor(osName: String): List<String> {
		val commands = mutableListOf<List<String>>()
		SystemUrlLauncher(osName) { cmd -> commands += cmd; FinishedProcess(0) }.open("http://localhost:9123/")
		return commands.single()
	}

	@Test
	fun systemLauncherUsesEachPlatformsOpener() {
		assertEquals(listOf("open", "http://localhost:9123/"), commandFor("Mac OS X"))
		assertEquals(
			listOf("rundll32", "url.dll,FileProtocolHandler", "http://localhost:9123/"),
			commandFor("Windows 11"),
		)
		assertEquals(listOf("xdg-open", "http://localhost:9123/"), commandFor("Linux"))
	}

	@Test
	fun systemLauncherFailsOnNonZeroExit() {
		assertFailsWith<IllegalStateException> {
			SystemUrlLauncher("Linux") { FinishedProcess(3) }.open("http://localhost:9123/")
		}
	}

	/** A process that has already exited with [code]. */
	private class FinishedProcess(private val code: Int) : Process() {
		override fun getOutputStream(): OutputStream = OutputStream.nullOutputStream()
		override fun getInputStream(): InputStream = InputStream.nullInputStream()
		override fun getErrorStream(): InputStream = InputStream.nullInputStream()
		override fun waitFor(): Int = code
		override fun exitValue(): Int = code
		override fun destroy() = Unit
	}
}
