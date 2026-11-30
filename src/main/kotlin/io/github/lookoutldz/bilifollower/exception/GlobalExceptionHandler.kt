package io.github.lookoutldz.bilifollower.exception

import io.github.lookoutldz.bilifollower.dto.ErrorResponse
import jakarta.validation.ConstraintViolationException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.method.annotation.HandlerMethodValidationException

@RestControllerAdvice
class GlobalExceptionHandler {

	private val log = LoggerFactory.getLogger(javaClass)

	@ExceptionHandler(NotLoggedInException::class)
	fun notLoggedIn(e: NotLoggedInException) =
		respond(HttpStatus.UNAUTHORIZED, ErrorResponse("NOT_LOGGED_IN", "Not logged in to Bilibili"))

	@ExceptionHandler(RiskCooldownException::class)
	fun riskCooldown(e: RiskCooldownException): ResponseEntity<ErrorResponse> {
		val remaining = e.remaining
		val body = if (remaining == null) {
			ErrorResponse("RISK_COOLDOWN", "Bilibili requests are stopped after repeated risk control; resume manually to continue")
		} else {
			val seconds = remaining.seconds.coerceAtLeast(0)
			ErrorResponse("RISK_COOLDOWN", "Bilibili requests are cooling down after risk control", seconds)
		}
		return respond(HttpStatus.TOO_MANY_REQUESTS, body)
	}

	@ExceptionHandler(RiskControlException::class)
	fun riskControl(e: RiskControlException) =
		respond(HttpStatus.TOO_MANY_REQUESTS, ErrorResponse("RISK_CONTROL", "Bilibili risk control triggered (code ${e.code})"))

	@ExceptionHandler(BilibiliApiException::class)
	fun bilibiliApi(e: BilibiliApiException) =
		respond(HttpStatus.BAD_GATEWAY, ErrorResponse("BILIBILI_ERROR", e.message ?: "Bilibili error"))

	@ExceptionHandler(
		MethodArgumentNotValidException::class,
		HandlerMethodValidationException::class,
		ConstraintViolationException::class,
		MethodArgumentTypeMismatchException::class,
		MissingServletRequestParameterException::class,
		HttpMessageNotReadableException::class,
	)
	fun validation(e: Exception) =
		respond(HttpStatus.BAD_REQUEST, ErrorResponse("VALIDATION_FAILED", "Request validation failed"))

	@ExceptionHandler(Exception::class)
	fun other(e: Exception): ResponseEntity<ErrorResponse> {
		// Framework exceptions that already carry an HTTP status (404, 405, ...) keep it.
		if (e is org.springframework.web.ErrorResponse) {
			val status = HttpStatus.resolve(e.statusCode.value()) ?: HttpStatus.INTERNAL_SERVER_ERROR
			return respond(status, ErrorResponse(status.name, status.reasonPhrase))
		}
		log.error("Unhandled exception", e)
		return respond(HttpStatus.INTERNAL_SERVER_ERROR, ErrorResponse("INTERNAL_ERROR", "Internal server error"))
	}

	private fun respond(status: HttpStatus, body: ErrorResponse) = ResponseEntity.status(status).body(body)
}
