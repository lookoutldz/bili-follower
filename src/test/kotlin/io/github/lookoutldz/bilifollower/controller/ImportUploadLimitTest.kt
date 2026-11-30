package io.github.lookoutldz.bilifollower.controller

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.core.io.ByteArrayResource
import org.springframework.http.HttpStatus
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * MockMvc does not enforce multipart size limits, so the 5 MB limit is checked against the real embedded server.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ImportUploadLimitTest {

	@LocalServerPort
	private var port: Int = 0

	private fun upload(size: Int): Pair<HttpStatus, String> {
		val body = LinkedMultiValueMap<String, Any>()
		body.add("file", object : ByteArrayResource(ByteArray(size) { ' '.code.toByte() }) {
			override fun getFilename() = "f.json"
		})
		try {
			val response = RestClient.builder().requestFactory(JdkClientHttpRequestFactory()).build().post()
				.uri("http://localhost:$port/api/import/preview")
				.header("X-Bili-Follower", "1")
				.body(body)
				.retrieve()
				.toEntity(String::class.java)
			return HttpStatus.valueOf(response.statusCode.value()) to response.body.orEmpty()
		} catch (e: RestClientResponseException) {
			return HttpStatus.valueOf(e.statusCode.value()) to e.responseBodyAsString
		}
	}

	@Test
	fun `a file over 5 MB is a 400 with a clear message`() {
		val (status, body) = upload(5 * 1024 * 1024 + 1)

		assertEquals(HttpStatus.BAD_REQUEST, status)
		assertTrue(body.contains("VALIDATION_FAILED") && body.contains("文件过大（最大 5 MB）"), body)
	}

	@Test
	fun `a file under the limit reaches the parser`() {
		val (status, body) = upload(1024)

		assertEquals(HttpStatus.BAD_REQUEST, status)
		assertTrue(body.contains("无法识别的文件格式"), body)
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
		}
	}
}
