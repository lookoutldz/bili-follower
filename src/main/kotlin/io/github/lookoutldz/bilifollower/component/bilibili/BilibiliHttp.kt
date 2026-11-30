package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.ResourceAccessException
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import java.net.URI
import java.time.Clock

/**
 * Bilibili HTTP client. Every call, including response-code mapping, runs inside [BilibiliGate.execute] so that
 * risk-control responses are seen by the gate. Cookie values are never logged.
 * Transport failures (connect/read timeouts, IO errors) and unreadable 2xx bodies become [BilibiliApiException]:
 * they are not risk hits and must not surface as internal errors.
 */
class BilibiliHttp(
	restClientBuilder: RestClient.Builder,
	private val gate: BilibiliGate,
	private val credentials: CredentialStore,
	private val wbiKeys: WbiKeyProvider,
	private val clock: Clock,
) {
	private val client: RestClient = restClientBuilder
		.defaultHeader(HttpHeaders.USER_AGENT, USER_AGENT)
		.defaultHeader(HttpHeaders.REFERER, "https://www.bilibili.com/")
		.build()

	fun <T> get(
		url: String,
		params: Map<String, Any?>,
		type: ParameterizedTypeReference<BiliResponse<T>>,
		exempt: Boolean = false,
		wbi: Boolean = false,
	): T {
		// The key provider may call nav through the gate, so it must run before this request takes the gate lock.
		val query: Map<String, Any?> =
			if (wbi) WbiSigner.sign(params, mixinKey(), clock.instant().epochSecond) else params
		return gate.execute(exempt) { getUnsigned(url, query, type) }
	}

	/**
	 * The WBI mixin key. Fetching it may call nav, which is exempt and never records hits itself; a risk-control
	 * answer there is recorded on the gate here, so callers retrying the signed request still meet a cooldown.
	 */
	private fun mixinKey(): String = try {
		wbiKeys.mixinKey()
	} catch (e: RiskControlException) {
		gate.recordRiskHit()
		throw e
	}

	private fun <T> getUnsigned(
		url: String,
		query: Map<String, Any?>,
		type: ParameterizedTypeReference<BiliResponse<T>>,
	): T {
		val uri = URI.create(withQuery(url, query))
		return requireData(
			unwrap(
				transport {
					client.get().uri(uri).header(HttpHeaders.COOKIE, cookieHeader())
						.exchange { _, res -> read(res.statusCode.value()) { res.bodyTo(type) } }
				},
			),
		)
	}

	/**
	 * Exempt GET that also returns the cookies from every `Set-Cookie` response header (name to value, attributes
	 * stripped). Used by QR login, where the session cookies arrive on the confirmed poll response.
	 */
	fun <T> getCapturingCookies(
		url: String,
		params: Map<String, Any?>,
		type: ParameterizedTypeReference<BiliResponse<T>>,
	): Pair<T, Map<String, String>> = gate.execute(true) {
		val uri = URI.create(withQuery(url, params))
		transport {
			client.get().uri(uri).header(HttpHeaders.COOKIE, cookieHeader()).exchange { _, res ->
				val body = read(res.statusCode.value()) { res.bodyTo(type) }
				requireData(unwrap(body)) to parseSetCookies(res.headers[HttpHeaders.SET_COOKIE].orEmpty())
			}
		}
	}

	fun <T> postForm(
		url: String,
		form: Map<String, Any?>,
		type: ParameterizedTypeReference<BiliResponse<T>>,
	): T = requireData(post(url, form, type))

	/** Write endpoints whose `data` may be absent or null. Same csrf, gate and error mapping as [postForm]. */
	fun postFormAction(url: String, form: Map<String, Any?>) {
		post(url, form, ACTION_TYPE)
	}

	private fun <T> post(
		url: String,
		form: Map<String, Any?>,
		type: ParameterizedTypeReference<BiliResponse<T>>,
	): T? {
		val csrf = credentials.csrf() ?: throw NotLoggedInException("Missing bili_jct cookie")
		val body = LinkedMultiValueMap<String, String>()
		for ((k, v) in form) if (v != null) body.add(k, v.toString())
		body.set("csrf", csrf)
		return gate.execute {
			unwrap(
				transport {
					client.post().uri(URI.create(url)).header(HttpHeaders.COOKIE, cookieHeader())
						.contentType(MediaType.APPLICATION_FORM_URLENCODED)
						.body(body)
						.exchange { _, res -> read(res.statusCode.value()) { res.bodyTo(type) } }
				},
			)
		}
	}

	/** Runs one HTTP exchange, mapping client-side failures to [BilibiliApiException]. Our own exceptions pass through. */
	private fun <R> transport(block: () -> R): R = try {
		block()
	} catch (e: ResourceAccessException) {
		throw BilibiliApiException(TRANSPORT_ERROR, "连接 B 站失败或超时，请稍后再试", e)
	} catch (e: RestClientException) {
		throw BilibiliApiException(TRANSPORT_ERROR, "B 站返回了无法解析的响应", e)
	}

	private fun cookieHeader(): String = credentials.cookies().entries.joinToString("; ") { "${it.key}=${it.value}" }

	private fun withQuery(url: String, params: Map<String, Any?>): String {
		val query = params.entries.filter { it.value != null }
			.joinToString("&") { "${WbiSigner.encode(it.key)}=${WbiSigner.encode(it.value.toString())}" }
		return if (query.isEmpty()) url else "$url${if ('?' in url) '&' else '?'}$query"
	}

	/** Maps HTTP status; the body is only parsed for 2xx responses. */
	private fun <R> read(status: Int, body: () -> R?): R? = when {
		status == 412 -> throw RiskControlException(412)
		status !in 200..299 -> throw BilibiliApiException(status, "B 站请求失败（HTTP $status）")
		else -> body()
	}

	private fun parseSetCookies(headers: List<String>): Map<String, String> {
		val cookies = LinkedHashMap<String, String>()
		for (header in headers) {
			val pair = header.substringBefore(';')
			val eq = pair.indexOf('=')
			if (eq > 0) cookies[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
		}
		return cookies
	}

	private fun <T> requireData(data: T?): T = data ?: throw BilibiliApiException(0, "B 站没有返回数据")

	/** Maps the Bilibili code; returns `data`, which may be null. */
	private fun <T> unwrap(response: BiliResponse<T>?): T? {
		if (response == null) throw BilibiliApiException(TRANSPORT_ERROR, "B 站返回了空响应")
		return when (response.code) {
			0 -> response.data
			-101 -> throw NotLoggedInException()
			-352, -412, -799 -> throw RiskControlException(response.code)
			else -> throw BilibiliApiException(response.code, response.message)
		}
	}

	private companion object {
		const val TRANSPORT_ERROR = -1
		val ACTION_TYPE = object : ParameterizedTypeReference<BiliResponse<Any>>() {}
		const val USER_AGENT =
			"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
	}
}
