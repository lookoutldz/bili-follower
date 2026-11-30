package io.github.lookoutldz.bilifollower.dto

import io.github.lookoutldz.bilifollower.enumeration.JobType
import io.github.lookoutldz.bilifollower.enumeration.Pace

/** [params] is stored as JSON and validated by the job type's handler. */
data class CreateJobRequest(
	val type: JobType,
	val pace: Pace = Pace.NORMAL,
	val params: Map<String, Any?> = emptyMap(),
)
