package io.github.lookoutldz.bilifollower.exception

/**
 * A non-success Bilibili response or a failed exchange. [code] is the Bilibili code, the HTTP status for non-2xx
 * responses, or -1 for transport failures and unreadable bodies.
 */
class BilibiliApiException(val code: Int, message: String, cause: Throwable? = null) : RuntimeException(message, cause)
