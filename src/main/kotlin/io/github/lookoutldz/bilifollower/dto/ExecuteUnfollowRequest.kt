package io.github.lookoutldz.bilifollower.dto

import io.github.lookoutldz.bilifollower.enumeration.Pace
import jakarta.validation.constraints.Size

/** [mids] absent means the whole pending list. */
data class ExecuteUnfollowRequest(
	val pace: Pace,
	@field:Size(min = 1, max = 500) val mids: List<Long>? = null,
)
