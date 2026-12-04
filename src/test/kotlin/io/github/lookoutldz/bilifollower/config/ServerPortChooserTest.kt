package io.github.lookoutldz.bilifollower.config

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.boot.web.server.PortInUseException
import org.springframework.mock.env.MockEnvironment
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ServerPortChooserTest {

	private val held = mutableListOf<ServerSocket>()

	@AfterEach
	fun release() = held.forEach(ServerSocket::close)

	/** A port another program is listening on. */
	private fun takenPort(): Int =
		ServerSocket(0, 50, InetAddress.getLoopbackAddress()).also { held += it }.localPort

	/** A port nobody listens on (free a moment ago). */
	private fun freePort(): Int = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { it.localPort }

	private fun chooser(port: Int? = null, defaultPort: Int, fallbackPorts: List<Int> = emptyList()): ServerPortChooser {
		val environment = MockEnvironment().withProperty("server.address", "127.0.0.1")
		port?.let { environment.setProperty("server.port", it.toString()) }
		return ServerPortChooser(environment, defaultPort, fallbackPorts)
	}

	@Test
	fun withoutASettingTheDefaultPortIsUsedWhenFree() {
		val default = freePort()

		assertEquals(default, chooser(defaultPort = default).choose())
	}

	@Test
	fun withoutASettingATakenDefaultPortMovesToTheFirstFreeFallback() {
		val taken = takenPort()
		val alsoTaken = takenPort()
		val free = freePort()

		assertEquals(free, chooser(defaultPort = taken, fallbackPorts = listOf(alsoTaken, free)).choose())
	}

	@Test
	fun withoutASettingAndNoFreeFallbackAnyFreePortIsUsed() {
		val taken = takenPort()

		assertEquals(0, chooser(defaultPort = taken, fallbackPorts = listOf(takenPort())).choose())
	}

	@Test
	fun aPortTheUserSetIsKeptWhenFree() {
		assertNull(chooser(port = freePort(), defaultPort = takenPort()).choose())
	}

	@Test
	fun aPortTheUserSetStopsStartupWhenTaken() {
		val taken = takenPort()

		val failure = assertFailsWith<PortInUseException> {
			chooser(port = taken, defaultPort = freePort(), fallbackPorts = listOf(freePort())).choose()
		}

		assertEquals(taken, failure.port)
	}

	@Test
	fun aRandomPortTheUserSetIsLeftToTheServer() {
		assertNull(chooser(port = 0, defaultPort = takenPort()).choose())
	}
}
