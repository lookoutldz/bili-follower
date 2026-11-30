package io.github.lookoutldz.bilifollower.enumeration

enum class JobStatus {
	QUEUED, RUNNING, PAUSED, COOLDOWN, STOPPED_RISK, DONE, FAILED, CANCELLED;

	val isActive: Boolean get() = this == RUNNING || this == COOLDOWN
	val isTerminal: Boolean get() = this == DONE || this == FAILED || this == CANCELLED
}
