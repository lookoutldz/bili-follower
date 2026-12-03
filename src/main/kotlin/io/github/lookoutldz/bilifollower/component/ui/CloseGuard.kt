package io.github.lookoutldz.bilifollower.component.ui

import io.github.lookoutldz.bilifollower.component.ApplicationShutdown
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component

/** Decides what closing the app window does: quit at once, or ask first while a job is still active. */
@Component
class CloseGuard internal constructor(
	private val activeJobs: () -> Boolean,
	private val quit: () -> Unit,
) {

	@Autowired
	constructor(jobs: JobRepository, shutdown: ApplicationShutdown) : this(
		activeJobs = { jobs.findByStatusIn(JobStatus.entries.filter { it.isActive }).isNotEmpty() },
		quit = shutdown::request,
	)

	/** Quits right away when no job is active; otherwise quits only if [confirm] returns true. */
	fun requestClose(confirm: () -> Boolean) {
		if (!activeJobs() || confirm()) quit()
	}
}
