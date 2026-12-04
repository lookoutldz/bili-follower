package io.github.lookoutldz.bilifollower.config

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.web.server.ConfigurableWebServerFactory
import org.springframework.boot.web.server.PortInUseException
import org.springframework.boot.web.server.WebServerFactoryCustomizer
import org.springframework.context.annotation.DependsOn
import org.springframework.core.env.Environment
import org.springframework.stereotype.Component
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.channels.ServerSocketChannel

/**
 * Picks the server's port before it starts, so another program on the port does not make the app quit without a word.
 * Without a `server.port` setting the app serves on 8080, or, when another program holds 8080, on the first free port
 * of 8081–8099 (any free port after that): the page and the app window follow the actual port, and
 * [io.github.lookoutldz.bilifollower.component.InstanceLock] records it for later launches. A port the user set is
 * kept; when it is taken, startup stops with [PortInUseException], which `main` reports to the user.
 *
 * Runs after the instance lock is taken, so a second launch of this app stops there and brings the running copy to
 * the front instead of reaching this check with the port that copy holds.
 */
@Component
@DependsOn("instanceLock")
class ServerPortChooser internal constructor(
	private val environment: Environment,
	private val defaultPort: Int,
	private val fallbackPorts: List<Int>,
) : WebServerFactoryCustomizer<ConfigurableWebServerFactory> {

	@Autowired
	constructor(environment: Environment) : this(environment, DEFAULT_PORT, FALLBACK_PORTS)

	private val log = LoggerFactory.getLogger(javaClass)

	override fun customize(factory: ConfigurableWebServerFactory) {
		choose()?.let(factory::setPort)
	}

	/** The port to serve on, or `null` to keep the one the user set. Throws [PortInUseException] when that is taken. */
	internal fun choose(): Int? {
		val address = environment.getProperty("server.address")?.let(InetAddress::getByName)
		val configured = environment.getProperty("server.port", Int::class.java)
		if (configured != null) {
			if (configured > 0 && !isFree(address, configured)) throw PortInUseException(configured)
			return null
		}
		if (isFree(address, defaultPort)) return defaultPort
		val fallback = fallbackPorts.firstOrNull { isFree(address, it) } ?: ANY_FREE_PORT
		log.warn(
			"Port {} is used by another program; serving on {} instead",
			defaultPort, if (fallback == ANY_FREE_PORT) "a free port" else "port $fallback",
		)
		return fallback
	}

	/** Binds the way the web server will (a server socket channel on [address]), so the answer matches its own. */
	private fun isFree(address: InetAddress?, port: Int): Boolean = try {
		ServerSocketChannel.open().use { it.bind(InetSocketAddress(address, port)) }
		true
	} catch (_: IOException) {
		false
	}

	private companion object {
		const val DEFAULT_PORT = 8080
		val FALLBACK_PORTS = (8081..8099).toList()
		const val ANY_FREE_PORT = 0
	}
}
