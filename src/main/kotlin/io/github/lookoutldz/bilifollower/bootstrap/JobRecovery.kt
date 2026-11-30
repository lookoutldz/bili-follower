package io.github.lookoutldz.bilifollower.bootstrap

import io.github.lookoutldz.bilifollower.service.job.JobPersister
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.stereotype.Component

/**
 * Jobs RUNNING when the application last stopped go back to QUEUED with their cursor, so they continue where they
 * left off. COOLDOWN jobs stay as they are: the gate's cooldown is persisted. Safe to run repeatedly.
 */
@Component
class JobRecovery(private val persister: JobPersister) : ApplicationRunner {

	private val log = LoggerFactory.getLogger(javaClass)

	override fun run(args: ApplicationArguments) {
		val requeued = persister.requeueRunning()
		if (requeued > 0) log.info("Requeued {} job(s) interrupted by the last shutdown", requeued)
	}
}
