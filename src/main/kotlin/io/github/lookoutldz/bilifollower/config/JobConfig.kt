package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.service.SettingsService
import io.github.lookoutldz.bilifollower.service.job.ConditionWaiter
import io.github.lookoutldz.bilifollower.service.job.JobEventSink
import io.github.lookoutldz.bilifollower.service.job.JobHandler
import io.github.lookoutldz.bilifollower.service.job.JobPersister
import io.github.lookoutldz.bilifollower.service.job.JobRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock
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

	/** Placeholder until job events are pushed to clients. */
	@Bean
	fun jobEventSink(): JobEventSink = JobEventSink { }
}
