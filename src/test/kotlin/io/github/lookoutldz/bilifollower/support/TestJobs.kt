package io.github.lookoutldz.bilifollower.support

import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.mockito.Mockito
import java.time.Instant

/** Job fixtures and a [JobRepository] stub for unit tests. */
object TestJobs {
	private val NOW = Instant.parse("2026-01-01T00:00:00Z")

	fun job(id: Long, status: JobStatus, done: Int = 0) = Job(
		id = id, type = JobType.SYNC_FEED, status = status, pace = Pace.NORMAL, params = "{}", cursor = null,
		total = 10, done = done, failed = 0, message = null, createdAt = NOW, startedAt = null, finishedAt = null,
		updatedAt = NOW,
	)

	fun response(id: Long, status: JobStatus, done: Int = 0) = JobResponse(
		id, JobType.SYNC_FEED, status, Pace.NORMAL, 10, done, 0, null, NOW, null, null, null, NOW,
	)

	/** A repository whose `findByStatusIn` returns the stored jobs with a status in the requested set. */
	fun repository(jobs: () -> List<Job>): JobRepository = Mockito.mock(JobRepository::class.java) { call ->
		if (call.method.name == "findByStatusIn") {
			val wanted = call.getArgument<Collection<JobStatus>>(0)
			jobs().filter { it.status in wanted }
		} else {
			null
		}
	}
}
