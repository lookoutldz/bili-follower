package io.github.lookoutldz.bilifollower

import io.github.lookoutldz.bilifollower.component.ui.PortInUseNotice
import io.github.lookoutldz.bilifollower.component.ui.UiMode
import io.github.lookoutldz.bilifollower.exception.AnotherInstanceRunningException
import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.web.server.PortInUseException
import org.springframework.context.ApplicationListener
import org.springframework.core.env.Environment
import java.awt.GraphicsEnvironment
import kotlin.system.exitProcess

@SpringBootApplication
class BiliFollowerApplication

fun main(args: Array<String>) {
	val application = SpringApplication(BiliFollowerApplication::class.java)
	val environment = EnvironmentCapture().also { application.addListeners(it) }
	try {
		application.run(*args)
	} catch (e: Exception) {
		val causes = generateSequence<Throwable>(e) { it.cause }
		// A second launch has already opened the running copy's page and logged why it stopped; end quietly.
		if (causes.any { it is AnotherInstanceRunningException }) return
		val portInUse = causes.filterIsInstance<PortInUseException>().firstOrNull() ?: throw e
		// Spring Boot has logged what happened; the packaged app has no terminal, so say it in a dialog as well.
		val ui = environment.value?.let { Binder.get(it).bind("bili-follower.ui", UiMode::class.java).orElse(null) }
		PortInUseNotice().report(portInUse.port, ui ?: UiMode.AUTO, GraphicsEnvironment.isHeadless())
		exitProcess(1)
	}
}

/** Keeps the environment of the startup, for reporting a failure after the context is gone. */
private class EnvironmentCapture : ApplicationListener<ApplicationEnvironmentPreparedEvent> {
	@Volatile
	var value: Environment? = null

	override fun onApplicationEvent(event: ApplicationEnvironmentPreparedEvent) {
		value = event.environment
	}
}
