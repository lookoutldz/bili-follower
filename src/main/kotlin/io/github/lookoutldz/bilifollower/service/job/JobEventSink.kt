package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.dto.JobResponse

/** Receives every persisted job state or progress change. Called outside transactions and job locks. */
fun interface JobEventSink {
	fun jobChanged(job: JobResponse)
}
