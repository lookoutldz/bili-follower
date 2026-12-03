package io.github.lookoutldz.bilifollower.component

import com.sun.net.httpserver.HttpServer
import org.junit.jupiter.api.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class RunningInstanceNotifierTest {

	private val notifier = HttpRunningInstanceNotifier()

	@Test
	fun postsShowWithTheClientHeader() {
		val received = LinkedBlockingQueue<Triple<String, String, String?>>()
		val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
		server.createContext("/") { exchange ->
			received.add(Triple(exchange.requestMethod, exchange.requestURI.path, exchange.requestHeaders.getFirst("X-Bili-Follower")))
			exchange.sendResponseHeaders(204, -1)
			exchange.close()
		}
		server.start()
		try {
			notifier.show("http://127.0.0.1:${server.address.port}/")

			val request = assertNotNull(received.poll(5, TimeUnit.SECONDS))
			assertEquals(Triple("POST", "/api/app:show", "1"), request)
		} finally {
			server.stop(0)
		}
	}

	@Test
	fun notifyingAClosedPortDoesNotThrow() {
		val port = ServerSocket(0, 0, InetAddress.getLoopbackAddress()).use { it.localPort }

		notifier.show("http://127.0.0.1:$port/")
	}
}
