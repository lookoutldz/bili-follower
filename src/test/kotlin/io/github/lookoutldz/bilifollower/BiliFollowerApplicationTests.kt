package io.github.lookoutldz.bilifollower

import org.junit.jupiter.api.Test
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files

@SpringBootTest
class BiliFollowerApplicationTests {

	@Test
	fun contextLoads() {
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("spring.datasource.url") { "jdbc:sqlite:${dataDir.resolve("test.db")}" }
		}
	}
}
