package io.github.lookoutldz.bilifollower.component.ui

import io.github.lookoutldz.bilifollower.component.ApplicationShutdown
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.slf4j.LoggerFactory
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

	private val log = LoggerFactory.getLogger(javaClass)

	/**
	 * Quits right away when no job is active; otherwise quits only if [confirm] returns true. When the jobs cannot be
	 * checked, a job may be active, so it asks as well. Returns whether the app is quitting.
	 */
	fun requestClose(confirm: () -> Boolean): Boolean {
		val quitting = !anyJobActive() || confirm()
		if (quitting) quit()
		return quitting
	}

	private fun anyJobActive(): Boolean = try {
		activeJobs()
	} catch (e: Exception) {
		log.warn("Could not check for active jobs before closing; asking to be safe", e)
		true
	}
}
