package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.exception.BilibiliApiException

/**
 * Result of one person's Bilibili action in a per-person job (fetch uploads, unfollow, follow import).
 *
 * A non-transport [BilibiliApiException] fails only that person, but [LIMIT] such failures in a row point to a
 * systemic problem (rate limit, daily limit, csrf, rejected parameters): the job then stops instead of going through
 * every remaining person. [consecutiveFailures] is kept in the handler's cursor and reset by any success or skip.
 */
data class PersonAttempt(
	val succeeded: Boolean,
	val consecutiveFailures: Int,
	/** Set when this failure reached [LIMIT]: the job must end FAILED with this message. */
	val stopMessage: String?,
) {
	companion object {
		const val LIMIT = 5
		private const val TRANSPORT_ERROR = -1

		/** A person skipped without a request; resets the run of failures. */
		val SKIPPED = PersonAttempt(succeeded = true, consecutiveFailures = 0, stopMessage = null)

		/**
		 * Runs [action] for one person, after [previousFailures] failures in a row. Transport failures and every other
		 * exception propagate for the runner to handle (retry, cooldown, ...).
		 */
		fun run(previousFailures: Int, action: () -> Unit): PersonAttempt = try {
			action()
			PersonAttempt(succeeded = true, consecutiveFailures = 0, stopMessage = null)
		} catch (e: BilibiliApiException) {
			if (e.code == TRANSPORT_ERROR) throw e
			val failures = previousFailures + 1
			val stop = if (failures >= LIMIT) "连续 $LIMIT 人失败，已停止：${e.message}" else null
			PersonAttempt(succeeded = false, consecutiveFailures = failures, stopMessage = stop)
		}
	}
}
