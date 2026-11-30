package io.github.lookoutldz.bilifollower.dto

import io.github.lookoutldz.bilifollower.component.bilibili.GateStatus
import io.github.lookoutldz.bilifollower.entity.Job
import io.github.lookoutldz.bilifollower.enumeration.JobStatus
import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace
import java.time.Instant

/**
 * A job for the client; [cooldownUntil] is the gate's cooldown end, set only while the job is COOLDOWN. [updatedAt]
 * orders versions of the same job: the client drops one older than what it already has.
 */
data class JobResponse(
	val id: Long,
	val type: JobType,
	val status: JobStatus,
	val pace: Pace,
	val total: Int?,
	val done: Int,
	val failed: Int,
	val message: String?,
	val createdAt: Instant,
	val startedAt: Instant?,
	val finishedAt: Instant?,
	val cooldownUntil: Instant?,
	val updatedAt: Instant,
) {
	companion object {
		fun of(job: Job, gate: GateStatus): JobResponse = JobResponse(
			id = requireNotNull(job.id) { "Only persisted jobs are returned" },
			type = job.type,
			status = job.status,
			pace = job.pace,
			total = job.total,
			done = job.done,
			failed = job.failed,
			message = job.message,
			createdAt = job.createdAt,
			startedAt = job.startedAt,
			finishedAt = job.finishedAt,
			cooldownUntil = if (job.status == JobStatus.COOLDOWN) gate.cooldownUntil else null,
			updatedAt = job.updatedAt,
		)
	}
}
