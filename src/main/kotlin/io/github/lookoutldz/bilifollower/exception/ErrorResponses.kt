package io.github.lookoutldz.bilifollower.exception

import io.github.lookoutldz.bilifollower.dto.ErrorResponse

/** Single source of the client-facing [ErrorResponse] for Bilibili-related exceptions. */
object ErrorResponses {

	fun notLoggedIn(): ErrorResponse = ErrorResponse("NOT_LOGGED_IN", "Not logged in to Bilibili")

	fun riskCooldown(e: RiskCooldownException): ErrorResponse {
		val remaining = e.remaining
			?: return ErrorResponse("RISK_COOLDOWN", "Bilibili requests are stopped after repeated risk control; resume manually to continue")
		return ErrorResponse("RISK_COOLDOWN", "Bilibili requests are cooling down after risk control", remaining.seconds.coerceAtLeast(0))
	}

	fun riskControl(e: RiskControlException): ErrorResponse =
		ErrorResponse("RISK_CONTROL", "Bilibili risk control triggered (code ${e.code})")

	fun bilibiliApi(e: BilibiliApiException): ErrorResponse = ErrorResponse("BILIBILI_ERROR", e.message ?: "Bilibili error")

	/** The response for a Bilibili-related exception, or null when [e] is not one of them. */
	fun forBilibili(e: Exception): ErrorResponse? = when (e) {
		is NotLoggedInException -> notLoggedIn()
		is RiskCooldownException -> riskCooldown(e)
		is RiskControlException -> riskControl(e)
		is BilibiliApiException -> bilibiliApi(e)
		else -> null
	}
}
