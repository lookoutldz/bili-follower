package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliAuthApi
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.dto.MeResponse
import io.github.lookoutldz.bilifollower.dto.QrCodeResponse
import io.github.lookoutldz.bilifollower.dto.QrState
import io.github.lookoutldz.bilifollower.dto.QrStatusResponse
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.repository.AccountRepository
import org.springframework.stereotype.Service

/**
 * QR login and account profile. Every Bilibili call happens outside any transaction; the repository and credential
 * store calls are individually short.
 */
@Service
class AuthService(
	private val api: BilibiliAuthApi,
	private val credentials: CredentialStore,
	private val accounts: AccountRepository,
) {

	fun createQr(): QrCodeResponse {
		val qr = api.generateQr()
		return QrCodeResponse(url = qr.url, key = qr.qrcodeKey)
	}

	fun poll(key: String): QrStatusResponse {
		val (poll, cookies) = api.pollQr(key)
		val state = when (poll.code) {
			CODE_CONFIRMED -> QrState.CONFIRMED
			CODE_WAITING -> QrState.WAITING
			CODE_SCANNED -> QrState.SCANNED
			CODE_EXPIRED -> QrState.EXPIRED
			else -> throw BilibiliApiException(poll.code, poll.message)
		}
		if (state == QrState.CONFIRMED) completeLogin(cookies)
		return QrStatusResponse(state)
	}

	/** The current profile, or null when there is no account or Bilibili says the login is no longer valid. */
	fun me(): MeResponse? {
		if (accounts.findById(ACCOUNT_ID).isEmpty) return null
		val nav = try {
			api.nav()
		} catch (_: NotLoggedInException) {
			return null
		}
		if (!nav.isLogin) return null
		return MeResponse(nav.mid, nav.uname, nav.face)
	}

	fun logout() = credentials.clear()

	private fun completeLogin(cookies: Map<String, String>) {
		if (cookies["SESSDATA"].isNullOrEmpty() || cookies["bili_jct"].isNullOrEmpty()) {
			throw BilibiliApiException(0, "Login confirmed but Bilibili sent no session cookies")
		}
		credentials.save(cookies)
		val spi = api.spi()
		credentials.save(cookies + mapOf("buvid3" to spi.b3, "buvid4" to spi.b4))
		val nav = api.nav()
		val account = accounts.findById(ACCOUNT_ID).orElseThrow { NotLoggedInException() }
		account.mid = nav.mid
		account.uname = nav.uname
		account.face = nav.face
		accounts.save(account)
	}

	private companion object {
		const val ACCOUNT_ID = 1
		const val CODE_CONFIRMED = 0
		const val CODE_WAITING = 86101
		const val CODE_SCANNED = 86090
		const val CODE_EXPIRED = 86038
	}
}
