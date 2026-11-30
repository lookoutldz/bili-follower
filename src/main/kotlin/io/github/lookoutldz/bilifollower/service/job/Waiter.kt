package io.github.lookoutldz.bilifollower.service.job

import java.time.Duration

/** Interruptible wait used by the job runner; tests replace it to avoid real sleeping. */
interface Waiter {
	/** Waits up to [timeout]; returns [WakeReason.WOKEN] early if [wake] was called since the last wait returned. */
	fun await(timeout: Duration): WakeReason

	/** Ends the current wait, or the next one if none is in progress. */
	fun wake()
}
