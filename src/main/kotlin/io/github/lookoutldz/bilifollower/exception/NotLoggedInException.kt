package io.github.lookoutldz.bilifollower.exception

/** Thrown when there is no usable Bilibili login (code -101, or no CSRF token for a write call). */
class NotLoggedInException(message: String = "Not logged in to Bilibili") : RuntimeException(message)
