package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.component.KeepAwake
import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.events.EventHub
import io.github.lookoutldz.bilifollower.repository.JobRepository
import io.github.lookoutldz.bilifollower.service.SettingsService
import io.github.lookoutldz.bilifollower.service.job.ConditionWaiter
import io.github.lookoutldz.bilifollower.service.job.JobEventSink
import io.github.lookoutldz.bilifollower.service.job.JobHandler
import io.github.lookoutldz.bilifollower.service.job.JobPersister
import io.github.lookoutldz.bilifollower.service.job.JobRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.random.RandomGenerator

@Configuration
class JobConfig {

	/** Started by `JobRunnerLauncher` once the application is ready; stopped on shutdown. */
	@Bean(destroyMethod = "stop")
	fun jobRunner(
		persister: JobPersister,
		handlers: List<JobHandler>,
		gate: BilibiliGate,
		settings: SettingsService,
		events: JobEventSink,
		clock: Clock,
	): JobRunner =
		JobRunner(persister, handlers, gate, settings, events, clock, ConditionWaiter(), RandomGenerator.getDefault())

	/** Single daemon thread for SSE heartbeats and cooldown-end events. */
	@Bean(destroyMethod = "shutdownNow")
	fun eventScheduler(): ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
		Thread(r, "event-scheduler").apply { isDaemon = true }
	}

	@Bean(initMethod = "start", destroyMethod = "stop")
	fun keepAwake(hub: EventHub, jobs: JobRepository): KeepAwake = KeepAwake(
		hub, jobs,
		{ cmd -> ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() },
		{ System.getProperty("os.name").orEmpty().contains("Mac") },
	)
}
