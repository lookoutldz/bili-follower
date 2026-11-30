package io.github.lookoutldz.bilifollower.dto

import jakarta.validation.constraints.Size

data class MidsRequest(@field:Size(min = 1, max = 500) val mids: List<Long>)
