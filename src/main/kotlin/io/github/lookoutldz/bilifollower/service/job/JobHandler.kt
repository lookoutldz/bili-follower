package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.enumeration.JobType

/**
 * Executes one [JobType]. Handlers are Spring beans; the runner and the job service find them by [type], at most one
 * per type. Neither method is called inside a transaction.
 */
interface JobHandler {
	val type: JobType

	/** Called once when the job is created: validates params, computes total and the first cursor. Throws BadRequestException for invalid params. */
	fun prepare(params: String): Prepared

	/**
	 * Performs one step: at most one Bilibili request plus one short transaction. Exceptions are handled by the runner
	 * (risk control → cooldown, not logged in → failed, transport failure → retried, others → failed).
	 */
	fun step(ctx: JobContext): StepOutcome
}
