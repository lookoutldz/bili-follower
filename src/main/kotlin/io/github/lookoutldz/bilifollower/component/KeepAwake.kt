package io.github.lookoutldz.bilifollower.component

import io.github.lookoutldz.bilifollower.component.events.EventHub
import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.slf4j.LoggerFactory
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Keeps a Mac awake with `caffeinate -i -w <pid>` while any job is RUNNING or COOLDOWN, and stops it when none is
 * left. At most one process runs at a time; a failure to start it is logged once.
 */
class KeepAwake(
	private val hub: EventHub,
	private val jobs: JobRepository,
	private val launcher: ProcessLauncher,
	private val isMac: () -> Boolean,
	private val pid: Long = ProcessHandle.current().pid(),
) {
	private val log = LoggerFactory.getLogger(javaClass)
	private val lock = ReentrantLock()
	private var process: Process? = null // guarded by [lock]
	private var warned = false // guarded by [lock]

	fun start() {
		hub.addJobListener(::onJob)
	}

	fun stop() = lock.withLock { release() }

	private fun onJob(job: JobResponse) {
		if (!isMac()) return
		if (job.status.isActive) {
			lock.withLock { acquire() }
		} else {
			// Another job may still be active, so ask the database rather than tracking per-job state.
			val anyActive = jobs.findByStatusIn(ACTIVE).isNotEmpty()
			lock.withLock { if (!anyActive) release() }
		}
	}

	private fun acquire() {
		if (process?.isAlive == true) return
		try {
			process = launcher.start(listOf("caffeinate", "-i", "-w", pid.toString()))
		} catch (e: Exception) {
			process = null
			if (!warned) {
				warned = true
				log.warn("Could not start caffeinate; the machine may sleep during jobs", e)
			}
		}
	}

	private fun release() {
		process?.destroy()
		process = null
	}

	private companion object {
		val ACTIVE = JobStatus.entries.filter { it.isActive }
	}
}
