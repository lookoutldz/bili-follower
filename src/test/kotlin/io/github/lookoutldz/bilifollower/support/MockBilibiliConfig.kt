package io.github.lookoutldz.bilifollower.support

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliHttp
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.component.bilibili.WbiKeyProvider
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.web.client.RestClient
import java.time.Clock

/** Replaces the real Bilibili client with one bound to a [MockRestServiceServer]. */
@TestConfiguration
class MockBilibiliConfig {

	private val builder = RestClient.builder()
	private val server: MockRestServiceServer = MockRestServiceServer.bindTo(builder).build()

	@Bean
	fun mockBilibiliServer(): MockRestServiceServer = server

	@Bean
	@Primary
	fun mockBilibiliHttp(gate: BilibiliGate, credentials: CredentialStore, wbiKeys: WbiKeyProvider): BilibiliHttp =
		BilibiliHttp(builder, gate, credentials, wbiKeys, Clock.systemUTC())
}
