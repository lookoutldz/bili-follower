package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.dto.ErrorResponse
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import tools.jackson.databind.ObjectMapper
import java.net.URI

/**
 * Protects the local API from other websites in the user's browser:
 * Host check (DNS rebinding), custom header (forces a CORS preflight that is never approved), Origin check.
 * No CORS mapping is registered anywhere, so cross-origin preflights are never approved.
 *
 * Deliberately NOT scoped by path: the raw request URI differs from what Spring MVC matches (percent-encoding,
 * `;` path parameters), so any prefix check can be bypassed. Every request is checked; the client header is
 * required for every method except GET, HEAD and OPTIONS (unknown methods therefore need it too).
 */
@Component
class LocalAccessFilter(
	properties: AppProperties,
	private val objectMapper: ObjectMapper,
) : OncePerRequestFilter() {

	private val devOrigins: Set<String> = properties.devOrigins.map { it.trim().lowercase() }.toSet()
	private val devHosts: Set<String> = devOrigins.mapNotNull { hostPortOf(it) }.toSet()

	override fun doFilterInternal(
		request: HttpServletRequest,
		response: HttpServletResponse,
		filterChain: FilterChain,
	) {
		val port = request.localPort
		val rejection = when {
			!isAllowedHost(request.getHeader(HttpHeaders.HOST), port) ->
				ErrorResponse("FORBIDDEN_HOST", "Host not allowed")
			request.method.uppercase() !in SAFE_METHODS && request.getHeader(CLIENT_HEADER) != CLIENT_HEADER_VALUE ->
				ErrorResponse("MISSING_CLIENT_HEADER", "Missing $CLIENT_HEADER header")
			!isAllowedOrigin(request.getHeader(HttpHeaders.ORIGIN), port) ->
				ErrorResponse("FORBIDDEN_ORIGIN", "Origin not allowed")
			else -> null
		}
		if (rejection == null) {
			filterChain.doFilter(request, response)
			return
		}
		response.status = HttpStatus.FORBIDDEN.value()
		response.contentType = MediaType.APPLICATION_JSON_VALUE
		response.characterEncoding = Charsets.UTF_8.name()
		response.writer.write(objectMapper.writeValueAsString(rejection))
	}

	private fun isAllowedHost(host: String?, port: Int): Boolean {
		if (host == null) return false
		val normalized = host.lowercase()
		if (normalized in devHosts) return true
		val name = normalized.substringBefore(':')
		if (name !in LOOPBACK_NAMES) return false
		val hostPort = normalized.substringAfter(':', "")
		return if (':' in normalized) hostPort == port.toString() else port == 80
	}

	private fun isAllowedOrigin(origin: String?, port: Int): Boolean {
		if (origin == null) return true
		val normalized = origin.lowercase()
		return normalized in devOrigins || LOOPBACK_NAMES.any { normalized == "http://$it:$port" }
	}

	private fun hostPortOf(origin: String): String? = runCatching {
		val uri = URI(origin)
		if (uri.host == null) null else if (uri.port == -1) uri.host else "${uri.host}:${uri.port}"
	}.getOrNull()

	private companion object {
		const val CLIENT_HEADER = "X-Bili-Follower"
		const val CLIENT_HEADER_VALUE = "1"
		val SAFE_METHODS = setOf("GET", "HEAD", "OPTIONS")
		val LOOPBACK_NAMES = setOf("localhost", "127.0.0.1")
	}
}
