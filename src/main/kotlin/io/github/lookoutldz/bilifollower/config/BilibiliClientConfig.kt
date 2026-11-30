package io.github.lookoutldz.bilifollower.config

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliHttp
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.component.bilibili.WbiKeyProvider
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.web.client.RestClient
import java.time.Clock

@Configuration
class BilibiliClientConfig {

	@Bean
	fun bilibiliHttp(
		gate: BilibiliGate,
		credentials: CredentialStore,
		wbiKeys: WbiKeyProvider,
	): BilibiliHttp = BilibiliHttp(RestClient.builder(), gate, credentials, wbiKeys, Clock.systemUTC())
}
