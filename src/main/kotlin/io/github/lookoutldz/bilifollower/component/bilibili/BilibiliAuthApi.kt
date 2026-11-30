package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliNav
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliQrGenerate
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliQrPoll
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliSpi
import org.springframework.core.ParameterizedTypeReference
import org.springframework.stereotype.Component

/** Login-related Bilibili endpoints. All of them are exempt from the risk-control gate. */
@Component
class BilibiliAuthApi(private val http: BilibiliHttp) {

	fun generateQr(): BiliQrGenerate = http.get(QR_GENERATE, emptyMap(), QR_GENERATE_TYPE, exempt = true)

	/** Returns the poll status and the cookies sent on the response (non-empty once the login is confirmed). */
	fun pollQr(key: String): Pair<BiliQrPoll, Map<String, String>> =
		http.getCapturingCookies(QR_POLL, mapOf("qrcode_key" to key), QR_POLL_TYPE)

	fun spi(): BiliSpi = http.get(SPI, emptyMap(), SPI_TYPE, exempt = true)

	fun nav(): BiliNav = http.get(NAV, emptyMap(), NAV_TYPE, exempt = true)

	private companion object {
		const val QR_GENERATE = "https://passport.bilibili.com/x/passport-login/web/qrcode/generate"
		const val QR_POLL = "https://passport.bilibili.com/x/passport-login/web/qrcode/poll"
		const val SPI = "https://api.bilibili.com/x/frontend/finger/spi"
		const val NAV = "https://api.bilibili.com/x/web-interface/nav"
		val QR_GENERATE_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliQrGenerate>>() {}
		val QR_POLL_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliQrPoll>>() {}
		val SPI_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliSpi>>() {}
		val NAV_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliNav>>() {}
	}
}
