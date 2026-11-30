package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

/**
 * Short job-table transactions for the runner and the job service. Performs no network calls; callers must not
 * call it from inside another transaction that also waits on job locks.
 */
@Component
class JobPersister(private val jobs: JobRepository, private val clock: Clock) {

	@Transactional(readOnly = true)
	fun find(id: Long): Job? = jobs.findById(id).orElse(null)

	@Transactional(readOnly = true)
	fun recent(): List<Job> = jobs.findTop50ByOrderByCreatedAtDescIdDesc()

	@Transactional(readOnly = true)
	fun unfinished(type: JobType): Job? = jobs.findByStatusIn(UNFINISHED).filter { it.type == type }.minByOrNull { it.createdAt }

	/** Saves [job] unless an unfinished job of its type exists (checked in the same transaction); null then. */
	@Transactional
	fun insertUnlessUnfinished(job: Job): Job? {
		if (unfinished(job.type) != null) return null
		return jobs.save(job)
	}

	/**
	 * The job the runner should work on: one left RUNNING/COOLDOWN (unchanged), else the oldest QUEUED one moved to
	 * RUNNING. Null when there is none.
	 */
	@Transactional
	fun claimNext(): Job? {
		jobs.findByStatusIn(ACTIVE).minWithOrNull(compareBy<Job>({ it.createdAt }, { it.id }))?.let { return it }
		val job = jobs.findFirstByStatusOrderByCreatedAtAscIdAsc(JobStatus.QUEUED) ?: return null
		val now = clock.instant()
		job.status = JobStatus.RUNNING
		job.startedAt = job.startedAt ?: now
		job.updatedAt = now
		return jobs.save(job)
	}

	/** Applies [change] to job [id] and saves it with a new `updatedAt`. */
	@Transactional
	fun update(id: Long, change: (Job) -> Unit): Job {
		val job = jobs.findById(id).orElseThrow { IllegalStateException("Job $id no longer exists") }
		change(job)
		job.updatedAt = clock.instant()
		return jobs.save(job)
	}

	/** Startup recovery: RUNNING jobs go back to QUEUED (cursor kept). Returns how many. */
	@Transactional
	fun requeueRunning(): Int {
		val running = jobs.findByStatusIn(listOf(JobStatus.RUNNING))
		val now = clock.instant()
		running.forEach {
			it.status = JobStatus.QUEUED
			it.updatedAt = now
		}
		jobs.saveAll(running)
		return running.size
	}

	private companion object {
		val ACTIVE = JobStatus.entries.filter { it.isActive }
		val UNFINISHED = JobStatus.entries.filterNot { it.isTerminal }
	}
}
