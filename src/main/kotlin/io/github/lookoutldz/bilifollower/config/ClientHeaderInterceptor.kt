package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.dto.ErrorResponse
import jakarta.servlet.DispatcherType
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.HandlerInterceptor
import tools.jackson.databind.ObjectMapper

/**
 * Requires [ClientHeader] on every request handled by a controller method, whatever the HTTP method. A cross-site
 * GET (e.g. `<img src>`) carries neither an Origin nor custom headers, so without this it could still drive exempt
 * Bilibili calls. Static resources are not handler methods and stay reachable for normal navigation.
 * Matching on the resolved handler instead of the path avoids path-encoding bypasses.
 */
@Component
class ClientHeaderInterceptor(private val objectMapper: ObjectMapper) : HandlerInterceptor {

	override fun preHandle(request: HttpServletRequest, response: HttpServletResponse, handler: Any): Boolean {
		if (handler !is HandlerMethod || request.dispatcherType == DispatcherType.ERROR) return true
		if (request.getHeader(ClientHeader.NAME) == ClientHeader.VALUE) return true
		response.status = HttpStatus.FORBIDDEN.value()
		response.contentType = MediaType.APPLICATION_JSON_VALUE
		response.characterEncoding = Charsets.UTF_8.name()
		response.writer.write(
			objectMapper.writeValueAsString(ErrorResponse("MISSING_CLIENT_HEADER", "缺少 ${ClientHeader.NAME} 请求头")),
		)
		return false
	}
}
