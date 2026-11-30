package io.github.lookoutldz.bilifollower.exception

import io.github.lookoutldz.bilifollower.dto.ErrorResponse
import jakarta.servlet.http.HttpServletResponse
import jakarta.validation.ConstraintViolationException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.async.AsyncRequestNotUsableException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.method.annotation.HandlerMethodValidationException

@RestControllerAdvice
class GlobalExceptionHandler(private val errors: ErrorResponses) {

	private val log = LoggerFactory.getLogger(javaClass)

	@ExceptionHandler(NotLoggedInException::class)
	fun notLoggedIn(e: NotLoggedInException) = respond(HttpStatus.UNAUTHORIZED, errors.notLoggedIn())

	@ExceptionHandler(RiskCooldownException::class)
	fun riskCooldown(e: RiskCooldownException) = respond(HttpStatus.TOO_MANY_REQUESTS, errors.riskCooldown(e))

	@ExceptionHandler(RiskControlException::class)
	fun riskControl(e: RiskControlException) = respond(HttpStatus.TOO_MANY_REQUESTS, errors.riskControl(e))

	@ExceptionHandler(BilibiliApiException::class)
	fun bilibiliApi(e: BilibiliApiException) = respond(HttpStatus.BAD_GATEWAY, errors.bilibiliApi(e))

	@ExceptionHandler(BadRequestException::class)
	fun badRequest(e: BadRequestException) =
		respond(HttpStatus.BAD_REQUEST, ErrorResponse("VALIDATION_FAILED", e.message ?: "请求参数不合法"))

	@ExceptionHandler(
		MethodArgumentNotValidException::class,
		HandlerMethodValidationException::class,
		ConstraintViolationException::class,
		MethodArgumentTypeMismatchException::class,
		MissingServletRequestParameterException::class,
		HttpMessageNotReadableException::class,
	)
	fun validation(e: Exception) =
		respond(HttpStatus.BAD_REQUEST, ErrorResponse("VALIDATION_FAILED", "请求参数不合法"))

	@ExceptionHandler(MaxUploadSizeExceededException::class)
	fun uploadTooLarge(e: MaxUploadSizeExceededException) =
		respond(HttpStatus.BAD_REQUEST, ErrorResponse("VALIDATION_FAILED", "文件过大（最大 5 MB）"))

	/** The client went away mid-stream (e.g. a closed SSE tab); nothing can be written, nothing is wrong. */
	@ExceptionHandler(AsyncRequestNotUsableException::class)
	fun clientGone(e: AsyncRequestNotUsableException): ResponseEntity<Void> {
		log.debug("Client disconnected: {}", e.message)
		return ResponseEntity.noContent().build()
	}

	@ExceptionHandler(Exception::class)
	fun other(e: Exception, response: HttpServletResponse): ResponseEntity<*> {
		// A stream already under way cannot carry a JSON error body; the converter lookup would fail again.
		if (response.isCommitted || response.contentType.orEmpty().startsWith(MediaType.TEXT_EVENT_STREAM_VALUE)) {
			log.debug("Exception after the response started", e)
			return ResponseEntity.noContent().build<Void>()
		}
		// Framework exceptions that already carry an HTTP status (404, 405, ...) keep it.
		if (e is org.springframework.web.ErrorResponse) {
			val status = HttpStatus.resolve(e.statusCode.value()) ?: HttpStatus.INTERNAL_SERVER_ERROR
			return respond(status, ErrorResponse(status.name, status.reasonPhrase))
		}
		log.error("Unhandled exception", e)
		return respond(HttpStatus.INTERNAL_SERVER_ERROR, ErrorResponse("INTERNAL_ERROR", "服务器内部错误"))
	}

	private fun respond(status: HttpStatus, body: ErrorResponse) = ResponseEntity.status(status).body(body)
}
