package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliHttp
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.component.bilibili.WbiKeyProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Clock
import java.time.Duration

@Configuration
class BilibiliClientConfig {

	@Bean
	fun bilibiliHttp(
		gate: BilibiliGate,
		credentials: CredentialStore,
		wbiKeys: WbiKeyProvider,
	): BilibiliHttp = BilibiliHttp(
		RestClient.builder().requestFactory(requestFactory()),
		gate,
		credentials,
		wbiKeys,
		Clock.systemUTC(),
	)

	/** Calls run while holding the gate lock, so they must never hang: bounded connect and read time. */
	private fun requestFactory(): JdkClientHttpRequestFactory {
		val httpClient = HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build()
		return JdkClientHttpRequestFactory(httpClient).apply { setReadTimeout(READ_TIMEOUT) }
	}

	private companion object {
		val CONNECT_TIMEOUT: Duration = Duration.ofSeconds(10)
		val READ_TIMEOUT: Duration = Duration.ofSeconds(20)
	}
}
