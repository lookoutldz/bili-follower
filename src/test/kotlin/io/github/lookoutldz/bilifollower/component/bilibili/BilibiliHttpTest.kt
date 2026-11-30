package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.support.TestGates
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import org.junit.jupiter.api.Test
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import java.net.SocketTimeoutException
import java.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BilibiliHttpTest {

	private class FakeCredentials(var cookies: Map<String, String>) : CredentialStore {
		override fun cookies() = cookies
		override fun save(cookies: Map<String, String>) {
			this.cookies = cookies
		}
		override fun clear() {
			cookies = emptyMap()
		}
		override fun csrf() = cookies["bili_jct"]
	}

	private data class Item(val name: String = "")

	private val type = object : ParameterizedTypeReference<BiliResponse<Item>>() {}

	private val builder = RestClient.builder()
	private val server = MockRestServiceServer.bindTo(builder).build()
	private val gate = TestGates.gate(Clock.systemUTC())
	private val creds = FakeCredentials(mapOf("SESSDATA" to "abc", "bili_jct" to "tok"))
	private val http = BilibiliHttp(builder, gate, creds, { "k".repeat(32) }, Clock.systemUTC())

	private fun json(body: String) = withSuccess(body, MediaType.APPLICATION_JSON)

	@Test
	fun codeZeroReturnsDataAndSendsHeaders() {
		server.expect(requestTo("https://api.bilibili.com/x/test?a=1"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header("Referer", "https://www.bilibili.com/"))
			.andExpect(header("Cookie", "SESSDATA=abc; bili_jct=tok"))
			.andRespond(json("""{"code":0,"message":"0","data":{"name":"x"}}"""))

		val result = http.get("https://api.bilibili.com/x/test", mapOf("a" to 1, "skip" to null), type)

		assertEquals(Item("x"), result)
		server.verify()
	}

	@Test
	fun notLoggedInCodeMapsToException() {
		server.expect(requestTo("https://api.bilibili.com/x/test"))
			.andRespond(json("""{"code":-101,"message":"not logged in"}"""))

		assertFailsWith<NotLoggedInException> { http.get("https://api.bilibili.com/x/test", emptyMap(), type) }
	}

	@Test
	fun riskCodeRaisesRiskControlAndCoolsGate() {
		server.expect(requestTo("https://api.bilibili.com/x/test"))
			.andRespond(json("""{"code":-352,"message":"risk"}"""))

		val e = assertFailsWith<RiskControlException> { http.get("https://api.bilibili.com/x/test", emptyMap(), type) }

		assertEquals(-352, e.code)
		assertEquals(GateMode.COOLDOWN, gate.status().mode)
	}

	@Test
	fun http412RaisesRiskControlAndCoolsGate() {
		server.expect(requestTo("https://api.bilibili.com/x/test"))
			.andRespond(withStatus(HttpStatus.PRECONDITION_FAILED).body("blocked"))

		val e = assertFailsWith<RiskControlException> { http.get("https://api.bilibili.com/x/test", emptyMap(), type) }

		assertEquals(412, e.code)
		assertEquals(GateMode.COOLDOWN, gate.status().mode)
	}

	@Test
	fun exemptRiskHitDoesNotCoolGate() {
		server.expect(requestTo("https://api.bilibili.com/x/test"))
			.andRespond(json("""{"code":-352,"message":"risk"}"""))

		assertFailsWith<RiskControlException> {
			http.get("https://api.bilibili.com/x/test", emptyMap(), type, exempt = true)
		}

		assertEquals(GateMode.OPEN, gate.status().mode)
	}

	@Test
	fun tooFrequentCodeMapsToRiskControl() {
		server.expect(requestTo("https://api.bilibili.com/x/test"))
			.andRespond(json("""{"code":-799,"message":"请求过于频繁，请稍后再试"}"""))

		val e = assertFailsWith<RiskControlException> { http.get("https://api.bilibili.com/x/test", emptyMap(), type) }

		assertEquals(-799, e.code)
		assertEquals(GateMode.COOLDOWN, gate.status().mode)
	}

	@Test
	fun riskControlFromWbiKeyPrefetchCoolsGateWithoutSendingTheRequest() {
		// The real provider fetches nav through the gate as an exempt call, which never records hits itself.
		val keys = WbiKeyProvider { gate.execute(exempt = true) { throw RiskControlException(-352) } }
		val wbiHttp = BilibiliHttp(builder, gate, creds, keys, Clock.systemUTC())

		assertFailsWith<RiskControlException> { wbiHttp.get("https://api.bilibili.com/x/w", mapOf("a" to 1), type, wbi = true) }

		assertEquals(GateMode.COOLDOWN, gate.status().mode)
		assertEquals(1, gate.status().consecutiveHits)
		server.verify()
	}

	@Test
	fun otherCodesAndStatusesMapToApiException() {
		server.expect(requestTo("https://api.bilibili.com/x/a"))
			.andRespond(json("""{"code":22001,"message":"nope"}"""))
		server.expect(requestTo("https://api.bilibili.com/x/b"))
			.andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("x"))

		val a = assertFailsWith<BilibiliApiException> { http.get("https://api.bilibili.com/x/a", emptyMap(), type) }
		val b = assertFailsWith<BilibiliApiException> { http.get("https://api.bilibili.com/x/b", emptyMap(), type) }

		assertEquals(22001, a.code)
		assertEquals("nope", a.message)
		assertEquals(502, b.code)
		assertEquals("B 站请求失败（HTTP 502）", b.message)
	}

	@Test
	fun wbiGetAddsSignature() {
		server.expect(requestTo(org.hamcrest.Matchers.matchesPattern("https://api\\.bilibili\\.com/x/w\\?a=1&w_rid=[0-9a-f]{32}&wts=\\d+")))
			.andRespond(json("""{"code":0,"message":"0","data":{"name":"w"}}"""))

		assertEquals(Item("w"), http.get("https://api.bilibili.com/x/w", mapOf("a" to 1), type, wbi = true))
		server.verify()
	}

	@Test
	fun postFormAddsCsrf() {
		server.expect(requestTo("https://api.bilibili.com/x/post"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(header("Cookie", "SESSDATA=abc; bili_jct=tok"))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
			.andExpect(content().string(org.hamcrest.Matchers.allOf(
				org.hamcrest.Matchers.containsString("fid=7"),
				org.hamcrest.Matchers.containsString("csrf=tok"),
			)))
			.andRespond(json("""{"code":0,"message":"0","data":{"name":"p"}}"""))

		assertEquals(Item("p"), http.postForm("https://api.bilibili.com/x/post", mapOf("fid" to 7), type))
		server.verify()
	}

	@Test
	fun postFormWithoutCsrfFailsWithoutNetwork() {
		creds.cookies = mapOf("SESSDATA" to "abc")

		assertFailsWith<NotLoggedInException> { http.postForm("https://api.bilibili.com/x/post", mapOf("fid" to 7), type) }
		server.verify()
	}

	@Test
	fun getWithoutDataFails() {
		server.expect(requestTo("https://api.bilibili.com/x/test"))
			.andRespond(json("""{"code":0,"message":"0"}"""))

		val e = assertFailsWith<BilibiliApiException> { http.get("https://api.bilibili.com/x/test", emptyMap(), type) }

		assertEquals(0, e.code)
		assertEquals("B 站没有返回数据", e.message)
	}

	@Test
	fun postFormWithoutDataFails() {
		server.expect(requestTo("https://api.bilibili.com/x/post"))
			.andRespond(json("""{"code":0,"message":"0","data":null}"""))

		assertFailsWith<BilibiliApiException> { http.postForm("https://api.bilibili.com/x/post", emptyMap(), type) }
	}

	@Test
	fun postFormActionAcceptsNullData() {
		server.expect(requestTo("https://api.bilibili.com/x/post"))
			.andExpect(content().string(org.hamcrest.Matchers.containsString("csrf=tok")))
			.andRespond(json("""{"code":0,"data":null}"""))

		http.postFormAction("https://api.bilibili.com/x/post", mapOf("fid" to 7))
		server.verify()
	}

	@Test
	fun postFormActionMapsRisk() {
		server.expect(requestTo("https://api.bilibili.com/x/post"))
			.andRespond(json("""{"code":-352,"message":"risk"}"""))

		assertFailsWith<RiskControlException> { http.postFormAction("https://api.bilibili.com/x/post", emptyMap()) }
		assertEquals(GateMode.COOLDOWN, gate.status().mode)
	}

	@Test
	fun ioFailureMapsToApiExceptionWithoutRiskHit() {
		server.expect(requestTo("https://api.bilibili.com/x/test"))
			.andRespond(withException(SocketTimeoutException("Read timed out")))

		assertFailsWith<BilibiliApiException> { http.get("https://api.bilibili.com/x/test", emptyMap(), type) }
		assertEquals(GateStatus(GateMode.OPEN, null, 0), gate.status())
	}

	@Test
	fun postIoFailureMapsToApiException() {
		server.expect(requestTo("https://api.bilibili.com/x/post"))
			.andRespond(withException(SocketTimeoutException("connect timed out")))

		assertFailsWith<BilibiliApiException> { http.postFormAction("https://api.bilibili.com/x/post", emptyMap()) }
		assertEquals(GateMode.OPEN, gate.status().mode)
	}

	@Test
	fun nonJsonSuccessBodyMapsToApiException() {
		server.expect(requestTo("https://api.bilibili.com/x/a"))
			.andRespond(withSuccess("<html>blocked</html>", MediaType.TEXT_HTML))
		server.expect(requestTo("https://api.bilibili.com/x/b"))
			.andRespond(json("not json"))

		assertFailsWith<BilibiliApiException> { http.get("https://api.bilibili.com/x/a", emptyMap(), type) }
		assertFailsWith<BilibiliApiException> { http.get("https://api.bilibili.com/x/b", emptyMap(), type) }
		assertEquals(GateStatus(GateMode.OPEN, null, 0), gate.status())
	}

	@Test
	fun `a wbi get with an empty key cache does not deadlock on the gate`() {
		val realGate = TestGates.gate(Clock.systemUTC())
		val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
		try {
			// The provider fetches keys through the gate from another thread, as nav would: it can only succeed
			// if the signed request is not already holding the gate lock.
			val keys = WbiKeyProvider {
				pool.submit<String> { realGate.execute(exempt = true) { "k".repeat(32) } }.get(2, java.util.concurrent.TimeUnit.SECONDS)
			}
			val wbiHttp = BilibiliHttp(builder, realGate, creds, keys, Clock.systemUTC())
			server.expect(requestTo(org.hamcrest.Matchers.allOf(
				org.hamcrest.Matchers.containsString("w_rid="), org.hamcrest.Matchers.containsString("wts="),
			))).andRespond(json("""{"code":0,"message":"0","data":{"name":"x"}}"""))

			val result = org.junit.jupiter.api.Assertions.assertTimeoutPreemptively<Item>(java.time.Duration.ofSeconds(2)) {
				wbiHttp.get("https://api.bilibili.com/x/test", mapOf("a" to 1), type, wbi = true)
			}

			assertEquals(Item("x"), result)
		} finally {
			pool.shutdownNow()
		}
	}
}
