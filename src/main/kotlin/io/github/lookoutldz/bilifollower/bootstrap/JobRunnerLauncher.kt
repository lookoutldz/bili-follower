package io.github.lookoutldz.bilifollower.bootstrap

import io.github.lookoutldz.bilifollower.service.job.JobRunner
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/** Starts the job runner once the application is ready (after [JobRecovery]). Disabled by `bili-follower.jobs.enabled=false`. */
@Component
@ConditionalOnProperty(prefix = "bili-follower.jobs", name = ["enabled"], matchIfMissing = true)
class JobRunnerLauncher(private val runner: JobRunner) {

	@EventListener(ApplicationReadyEvent::class)
	fun start() = runner.start()
}
