package io.github.lookoutldz.bilifollower.dto

data class ErrorResponse(val code: String, val message: String, val retryAfterSeconds: Long? = null)
