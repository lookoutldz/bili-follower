package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.BiliFollowerApplication
import io.github.lookoutldz.bilifollower.exception.AnotherInstanceRunningException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.web.server.PortInUseException
import org.springframework.boot.web.server.context.WebServerApplicationContext
import org.springframework.context.ConfigurableApplicationContext
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/** Starts the whole app with a real server, the way `main` does, to see how a taken port ends the startup. */
class ServerPortStartupTest {

	private fun start(dataDir: Path, port: Int): ConfigurableApplicationContext =
		SpringApplicationBuilder(BiliFollowerApplication::class.java).run(
			"--server.port=$port", "--bili-follower.data-dir=$dataDir", "--bili-follower.ui=none",
		)

	private fun causes(e: Throwable) = generateSequence(e) { it.cause }.toList()

	@Test
	fun anotherProgramOnTheSetPortStopsStartupWithPortInUse(@TempDir dataDir: Path) {
		ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { other ->
			val failure = assertFails { start(dataDir, other.localPort).close() }

			val portInUse = causes(failure).filterIsInstance<PortInUseException>().single()
			assertEquals(other.localPort, portInUse.port)
		}
	}

	@Test
	fun aSecondLaunchOnTheSamePortHandsOverToTheRunningCopy(@TempDir dataDir: Path) {
		start(dataDir, 0).use { first ->
			val port = (first as WebServerApplicationContext).webServer!!.port

			val failure = assertFails { start(dataDir, port).close() }

			// Stopped by the instance lock (which asks the running copy to show itself), not by the port check.
			assertTrue(causes(failure).any { it is AnotherInstanceRunningException })
			assertTrue(causes(failure).none { it is PortInUseException })
		}
	}
}
