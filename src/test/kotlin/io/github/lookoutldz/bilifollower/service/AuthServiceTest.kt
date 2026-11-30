package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.dto.QrState
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.repository.AccountRepository
import io.github.lookoutldz.bilifollower.support.Fixtures
import io.github.lookoutldz.bilifollower.support.MockBilibiliConfig
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withServerError
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
@Import(MockBilibiliConfig::class)
class AuthServiceTest @Autowired constructor(
	private val auth: AuthService,
	private val server: MockRestServiceServer,
	private val store: CredentialStore,
	private val accounts: AccountRepository,
) {

	private val pollUrl = "https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=KEY123"

	@BeforeEach
	fun reset() {
		server.reset()
		store.clear()
	}

	private fun json(name: String) = withSuccess(Fixtures.load(name), MediaType.APPLICATION_JSON)

	@Test
	fun createQrReturnsUrlAndKey() {
		server.expect(requestTo("https://passport.bilibili.com/x/passport-login/web/qrcode/generate"))
			.andRespond(json("qrcode_generate.json"))

		val qr = auth.createQr()

		assertEquals("KEY123", qr.key)
		assertTrue(qr.url.contains("qrcode_key=KEY123"))
		server.verify()
	}

	@Test
	fun pollWaiting() {
		server.expect(requestTo(pollUrl)).andRespond(json("qrcode_poll_waiting.json"))
		assertEquals(QrState.WAITING, auth.poll("KEY123").state)
		assertEquals(emptyMap(), store.cookies())
	}

	@Test
	fun pollScanned() {
		server.expect(requestTo(pollUrl)).andRespond(json("qrcode_poll_scanned.json"))
		assertEquals(QrState.SCANNED, auth.poll("KEY123").state)
		assertEquals(emptyMap(), store.cookies())
	}

	@Test
	fun pollConfirmedSavesCookiesAndAccount() {
		server.expect(requestTo(pollUrl)).andRespond(
			withSuccess(Fixtures.load("qrcode_poll_confirmed.json"), MediaType.APPLICATION_JSON)
				.header(HttpHeaders.SET_COOKIE, "SESSDATA=sess%2Cvalue; Path=/; Domain=bilibili.com; HttpOnly; Secure")
				.header(HttpHeaders.SET_COOKIE, "bili_jct=jct123; Path=/; Domain=bilibili.com")
				.header(HttpHeaders.SET_COOKIE, "DedeUserID=12345; Path=/; Domain=bilibili.com"),
		)
		server.expect(requestTo("https://api.bilibili.com/x/frontend/finger/spi")).andRespond(json("spi.json"))
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav"))
			.andExpect(header("Cookie", org.hamcrest.Matchers.containsString("buvid3=B3-VALUE")))
			.andRespond(json("nav.json"))

		assertEquals(QrState.CONFIRMED, auth.poll("KEY123").state)

		val cookies = store.cookies()
		assertEquals("sess%2Cvalue", cookies["SESSDATA"])
		assertEquals("jct123", cookies["bili_jct"])
		assertEquals("12345", cookies["DedeUserID"])
		assertEquals("B3-VALUE", cookies["buvid3"])
		assertEquals("B4-VALUE", cookies["buvid4"])
		val account = accounts.findById(1).get()
		assertEquals(12345L, account.mid)
		assertEquals("tester", account.uname)
		assertEquals("https://i0.hdslb.com/face.jpg", account.face)
		server.verify()
	}

	private fun confirmedWithCookies() = withSuccess(Fixtures.load("qrcode_poll_confirmed.json"), MediaType.APPLICATION_JSON)
		.header(HttpHeaders.SET_COOKIE, "SESSDATA=sess; Path=/")
		.header(HttpHeaders.SET_COOKIE, "bili_jct=jct123; Path=/")

	@Test
	fun navFailureClearsCredentials() {
		server.expect(requestTo(pollUrl)).andRespond(confirmedWithCookies())
		server.expect(requestTo("https://api.bilibili.com/x/frontend/finger/spi")).andRespond(json("spi.json"))
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav")).andRespond(withServerError())
		assertFailsWith<BilibiliApiException> { auth.poll("KEY123") }
		assertEquals(emptyMap(), store.cookies())
		assertTrue(accounts.findById(1).isEmpty)
	}

	@Test
	fun navNotLoggedInClearsCredentials() {
		server.expect(requestTo(pollUrl)).andRespond(confirmedWithCookies())
		server.expect(requestTo("https://api.bilibili.com/x/frontend/finger/spi")).andRespond(json("spi.json"))
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav")).andRespond(json("nav_not_logged_in.json"))
		assertFailsWith<NotLoggedInException> { auth.poll("KEY123") }
		assertEquals(emptyMap(), store.cookies())
	}

	@Test
	fun navWithZeroMidClearsCredentials() {
		server.expect(requestTo(pollUrl)).andRespond(confirmedWithCookies())
		server.expect(requestTo("https://api.bilibili.com/x/frontend/finger/spi")).andRespond(json("spi.json"))
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav"))
			.andRespond(withSuccess("""{"code":0,"data":{"isLogin":true,"mid":0,"uname":"","face":""}}""", MediaType.APPLICATION_JSON))
		assertFailsWith<NotLoggedInException> { auth.poll("KEY123") }
		assertEquals(emptyMap(), store.cookies())
	}

	@Test
	fun spiFailureStillCompletesLogin() {
		server.expect(requestTo(pollUrl)).andRespond(confirmedWithCookies())
		server.expect(requestTo("https://api.bilibili.com/x/frontend/finger/spi")).andRespond(withServerError())
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav")).andRespond(json("nav.json"))
		assertEquals(QrState.CONFIRMED, auth.poll("KEY123").state)
		assertEquals("sess", store.cookies()["SESSDATA"])
		assertNull(store.cookies()["buvid3"])
		assertEquals(12345L, accounts.findById(1).get().mid)
	}

	@Test
	fun expiredQr() {
		server.expect(requestTo(pollUrl)).andRespond(json("qrcode_poll_expired.json"))
		assertEquals(QrState.EXPIRED, auth.poll("KEY123").state)
		assertEquals(emptyMap(), store.cookies())
	}

	@Test
	fun confirmedWithoutSessionCookieFails() {
		server.expect(requestTo(pollUrl)).andRespond(json("qrcode_poll_confirmed.json"))
		assertFailsWith<BilibiliApiException> { auth.poll("KEY123") }
		assertEquals(emptyMap(), store.cookies())
	}

	@Test
	fun meIsNullWithoutAccount() {
		assertNull(auth.me())
	}

	@Test
	fun meIsNullWhenNavSaysNotLoggedIn() {
		store.save(mapOf("SESSDATA" to "s", "bili_jct" to "j"))
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav")).andRespond(json("nav_not_logged_in.json"))
		assertNull(auth.me())
	}

	@Test
	fun meReturnsProfileAndLogoutClears() {
		store.save(mapOf("SESSDATA" to "s", "bili_jct" to "j"))
		server.expect(requestTo("https://api.bilibili.com/x/web-interface/nav")).andRespond(json("nav.json"))

		val me = checkNotNull(auth.me())
		assertEquals(12345L, me.mid)
		assertEquals("tester", me.uname)

		auth.logout()
		assertEquals(emptyMap(), store.cookies())
		assertTrue(accounts.findById(1).isEmpty)
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
			registry.add("bili-follower.gate.min-interval") { "0s" }
		}
	}
}
