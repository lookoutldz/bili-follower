package io.github.lookoutldz.bilifollower.service.job

/** Result of [JobHandler.prepare]: [total] null when unknown; [message] is shown with the job (Chinese, user-facing). */
data class Prepared(val total: Int?, val cursor: String?, val message: String? = null)
