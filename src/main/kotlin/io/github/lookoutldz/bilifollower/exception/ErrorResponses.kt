package io.github.lookoutldz.bilifollower.exception

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.GateMode
import io.github.lookoutldz.bilifollower.dto.ErrorResponse
import org.springframework.stereotype.Component

/**
 * Single source of the client-facing [ErrorResponse] for Bilibili-related exceptions. Reads the gate so that
 * RISK_CONTROL responses carry the cooldown that the hit has just started. Gate reads never wait for its lock.
 */
@Component
class ErrorResponses(private val gate: BilibiliGate) {

	fun notLoggedIn(): ErrorResponse = ErrorResponse("NOT_LOGGED_IN", "未登录 B 站，请先扫码登录")

	fun riskCooldown(e: RiskCooldownException): ErrorResponse {
		val remaining = e.remaining ?: return ErrorResponse("RISK_COOLDOWN", STOPPED_MESSAGE)
		return ErrorResponse("RISK_COOLDOWN", "触发了 B 站风控，正在冷却", remaining.seconds.coerceAtLeast(0))
	}

	/** The gate has already recorded the hit, so its state gives `retryAfterSeconds` (null when STOPPED). */
	fun riskControl(e: RiskControlException): ErrorResponse {
		if (gate.status().mode == GateMode.STOPPED) return ErrorResponse("RISK_CONTROL", STOPPED_MESSAGE)
		// No cooldown: an exempt call (login, QR polling) hit risk control, which never pauses the gate.
		val remaining = gate.cooldownRemaining()?.seconds?.coerceAtLeast(0)
			?: return ErrorResponse("RISK_CONTROL", "触发了 B 站风控（代码 ${e.code}），请稍后再试")
		return ErrorResponse("RISK_CONTROL", "触发了 B 站风控（代码 ${e.code}），已暂停请求", remaining)
	}

	fun bilibiliApi(e: BilibiliApiException): ErrorResponse = ErrorResponse("BILIBILI_ERROR", e.message ?: "B 站返回错误")

	/** The response for a Bilibili-related exception, or null when [e] is not one of them. */
	fun forBilibili(e: Exception): ErrorResponse? = when (e) {
		is NotLoggedInException -> notLoggedIn()
		is RiskCooldownException -> riskCooldown(e)
		is RiskControlException -> riskControl(e)
		is BilibiliApiException -> bilibiliApi(e)
		else -> null
	}

	private companion object {
		const val STOPPED_MESSAGE = "已因风控停止：建议等待数小时后在页面上点「恢复」"
	}
}
