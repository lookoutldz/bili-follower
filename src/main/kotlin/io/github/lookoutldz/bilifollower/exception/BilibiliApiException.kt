package io.github.lookoutldz.bilifollower.exception

/** A non-success Bilibili response. [code] is the Bilibili code, or the HTTP status for non-2xx responses. */
class BilibiliApiException(val code: Int, message: String) : RuntimeException(message)
