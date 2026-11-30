package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@SpringBootTest
class ImportServiceTest @Autowired constructor(
	private val service: ImportService,
	private val followers: FollowerRepository,
) {

	@BeforeEach
	fun reset() {
		followers.deleteAll()
		followers.save(
			Follower(
				mid = 2, uname = "已关注", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
				isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
				uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = null,
			),
		)
	}

	private fun preview(json: String) = service.preview(json.toByteArray())

	@Test
	fun `parses the project format and marks people already followed`() {
		val r = preview(
			"""{"format":"bili-follower/v1","exportedAt":"2026-01-01T00:00:00Z","followings":[
			{"mid":1,"uname":"甲","sign":"","groups":[],"followedAt":null,"recentTitles":[]},
			{"mid":2,"uname":"乙","sign":"","groups":[],"followedAt":null,"recentTitles":[]}]}""",
		)

		assertEquals(2, r.total)
		assertEquals(1, r.alreadyFollowing)
		assertEquals(listOf(1L to false, 2L to true), r.items.map { it.mid to it.alreadyFollowing })
		assertEquals("甲", r.items[0].uname)
	}

	@Test
	fun `parses the old python array format and accepts numeric string uids`() {
		val r = preview("""[{"用户名":"毕导","UID":254463269,"签名":"x"},{"用户名":"b","UID":"3"}]""")

		assertEquals(listOf(254463269L, 3L), r.items.map { it.mid })
		assertEquals("毕导", r.items[0].uname)
	}

	@Test
	fun `duplicate uids are collapsed`() {
		val r = preview("""[{"UID":5},{"UID":5},{"UID":"5"}]""")

		assertEquals(1, r.total)
		assertEquals(listOf(5L), r.items.map { it.mid })
	}

	@Test
	fun `unknown or invalid content is rejected`() {
		for (bad in listOf("not json", """{"a":1}""", """[1,2]""", """[{"name":"x"}]""", "{\"format\":\"other/v1\",\"followings\":[]}", "")) {
			val e = assertFailsWith<BadRequestException>(bad) { preview(bad) }
			assertEquals("无法识别的文件格式", e.message)
		}
	}

	@Test
	fun `uids must be positive integers`() {
		for (bad in listOf("0", "-3", "1.5", "\"abc\"", "null", "true", "99999999999999999999")) {
			assertFailsWith<BadRequestException>(bad) { preview("""[{"UID":$bad}]""") }
		}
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
