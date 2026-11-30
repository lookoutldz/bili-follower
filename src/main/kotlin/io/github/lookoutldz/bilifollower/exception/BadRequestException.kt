package io.github.lookoutldz.bilifollower.exception

/** A rejected request. [message] is our own text and is safe to show to the client. */
class BadRequestException(message: String) : RuntimeException(message)
