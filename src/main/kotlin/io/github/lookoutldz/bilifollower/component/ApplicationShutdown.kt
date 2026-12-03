package io.github.lookoutldz.bilifollower.component

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.SpringApplication
import org.springframework.context.ApplicationContext
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.system.exitProcess

/**
 * Quits the app on request from the page, which is the only way to stop it when it runs without a terminal. The
 * context closes as on Ctrl+C (running jobs are requeued at the next start), then the process exits.
 */
@Component
class ApplicationShutdown internal constructor(
	private val context: ApplicationContext,
	private val exit: (Int) -> Unit,
	private val responseGrace: Duration,
) {

	@Autowired
	constructor(context: ApplicationContext) : this(context, { exitProcess(it) }, Duration.ofMillis(300))

	private val log = LoggerFactory.getLogger(javaClass)
	private val requested = AtomicBoolean(false)

	/** Starts shutting down after a short pause that lets the current response reach the browser. Idempotent. */
	fun request() {
		if (!requested.compareAndSet(false, true)) return
		log.info("Quit requested from the page")
		Thread.ofPlatform().name("app-shutdown").start {
			Thread.sleep(responseGrace)
			exit(SpringApplication.exit(context))
		}
	}
}
