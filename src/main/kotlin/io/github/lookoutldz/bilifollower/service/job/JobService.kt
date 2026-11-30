package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.dto.JobResponse
import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import org.springframework.stereotype.Service
import java.time.Clock

/**
 * Creates, lists and controls jobs. Not transactional: control goes through the [JobRunner], whose lock must never
 * be taken while holding a database connection, so callers must not call these methods inside a transaction.
 */
@Service
class JobService(
	private val persister: JobPersister,
	handlers: List<JobHandler>,
	private val runner: JobRunner,
	private val gate: BilibiliGate,
	private val events: JobEventSink,
	private val clock: Clock,
) {
	private val handlers = handlers.associateBy { it.type }

	/** Validates [params] with the type's handler and queues the job. At most one unfinished job per type. */
	fun create(type: JobType, pace: Pace, params: String): JobResponse {
		val handler = handlers[type] ?: throw BadRequestException("暂不支持该任务类型")
		if (activeOrQueued(type) != null) throw BadRequestException(DUPLICATE)
		val prepared = handler.prepare(params)
		val now = clock.instant()
		val job = persister.insertUnlessUnfinished(
			Job(
				id = null, type = type, status = JobStatus.QUEUED, pace = pace, params = params,
				cursor = prepared.cursor, total = prepared.total, done = 0, failed = 0, message = prepared.message,
				createdAt = now, startedAt = null, finishedAt = null, updatedAt = now,
			),
		) ?: throw BadRequestException(DUPLICATE)
		val response = response(job)
		events.jobChanged(response)
		runner.wake()
		return response
	}

	/** The 50 most recent jobs, newest first. */
	fun list(): List<JobResponse> {
		val status = gate.status()
		return persister.recent().map { JobResponse.of(it, status) }
	}

	fun pause(id: Long): JobResponse = response(runner.pause(id))

	fun resume(id: Long): JobResponse = response(runner.resume(id))

	fun cancel(id: Long): JobResponse = response(runner.cancel(id))

	/** The unfinished (not DONE/FAILED/CANCELLED) job of [type], if any. */
	fun activeOrQueued(type: JobType): Job? = persister.unfinished(type)

	private fun response(job: Job) = JobResponse.of(job, gate.status())

	private companion object {
		const val DUPLICATE = "已有同类任务未完成"
	}
}
