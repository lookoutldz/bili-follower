package io.github.lookoutldz.bilifollower.exception

/** Thrown by the Bilibili client when a response indicates risk control (e.g. code -412). */
class RiskControlException(val code: Int) : RuntimeException("Bilibili risk control triggered, code=$code")
