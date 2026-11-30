package io.github.lookoutldz.bilifollower.service.job

/** Result of one [JobHandler.step]. A null [message] keeps the job's current message. */
sealed interface StepOutcome {
	data class Progress(
		val cursor: String?,
		val doneDelta: Int,
		val failedDelta: Int = 0,
		val message: String? = null,
	) : StepOutcome

	/** The job is complete; the deltas count the items handled by this last step. */
	data class Finished(
		val message: String? = null,
		val doneDelta: Int = 0,
		val failedDelta: Int = 0,
	) : StepOutcome
}
