package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import io.github.lookoutldz.bilifollower.service.UploadsService
import io.github.lookoutldz.bilifollower.support.Fixtures
import io.github.lookoutldz.bilifollower.support.MockBilibiliConfig
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount.manyTimes
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
@Import(MockBilibiliConfig::class, SyncFeedHandlerTest.FixedClockConfig::class)
class SyncFeedHandlerTest @Autowired constructor(
	private val handler: SyncFeedHandler,
	private val server: MockRestServiceServer,
	private val store: CredentialStore,
	private val followers: FollowerRepository,
	private val videos: VideoRepository,
	private val mapper: ObjectMapper,
	private val gate: BilibiliGate,
	private val uploads: UploadsService,
) {

	@TestConfiguration
	class FixedClockConfig {
		@Bean
		@Primary
		fun fixedClock(): Clock = Clock.fixed(NOW, ZoneOffset.UTC)
	}

	private fun json(name: String) = withSuccess(Fixtures.load(name), MediaType.APPLICATION_JSON)

	@BeforeEach
	fun reset() {
		server.reset()
		gate.resumeManually() // the risk-control test leaves the gate cooling down
		videos.deleteAll()
		followers.deleteAll()
		store.clear()
		store.save(mapOf("SESSDATA" to "s", "bili_jct" to "j"))
		for (mid in listOf(1001L, 1002L, 1003L)) {
			followers.save(
				Follower(
					mid = mid, uname = "u$mid", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
					isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
					uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = null,
				),
			)
		}
	}

	/** A lookback long enough that the fixture videos (October 2025) are inside the window. */
	private fun prepareLong() = handler.prepare("""{"lookbackDays": 36500}""")

	private fun ctx(cursor: String?) = JobContext(1, "{}", cursor)

	@Test
	fun `walks two pages, skips non-archive items and marks quiet followers`() {
		server.expect(requestTo(org.hamcrest.Matchers.allOf(
			org.hamcrest.Matchers.containsString("feed/all?type=video&timezone_offset=-480&page=1"),
			org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("offset=1")),
		))).andRespond(json("feed_page1.json"))
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=2&offset=111111111111111111")))
			.andRespond(json("feed_page2.json"))

		val prepared = prepareLong()
		assertNull(prepared.total)
		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		assertEquals(2, first.doneDelta)
		val last = assertIs<StepOutcome.Finished>(handler.step(ctx(first.cursor)))
		assertEquals(1, last.doneDelta)
		assertEquals(
			"已获取 3 个视频（覆盖 2 位 UP 主）。B 站动态流只能回溯到 2025-10-09，更早的投稿需用「补全活跃度未知的人」查询",
			last.message,
		)
		server.verify()

		assertEquals(setOf("BV1aaaaaaaa1", "BV1bbbbbbbb2", "BV1cccccccc3"), videos.findAll().map { it.bvid }.toSet())
		assertEquals(3723, videos.findById("BV1cccccccc3").get().duration)
		assertEquals(754, videos.findById("BV1aaaaaaaa1").get().duration)
		assertEquals(0, videos.findById("BV1bbbbbbbb2").get().duration) // "45" is not mm:ss
		assertNull(followers.findById(1001).get().quietSince)
		assertNull(followers.findById(1002).get().quietSince)
		assertEquals(Instant.ofEpochSecond(1760000000), followers.findById(1003).get().quietSince)
		assertEquals(Instant.ofEpochSecond(1760100000), followers.findById(1001).get().lastUploadAt)
	}

	@Test
	fun `stops at the first page older than the cutoff and still marks`() {
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1"))).andRespond(json("feed_page1.json"))

		val prepared = handler.prepare("""{"lookbackDays": 30}""")
		val out = assertIs<StepOutcome.Finished>(handler.step(ctx(prepared.cursor)))

		assertEquals(2, out.doneDelta)
		server.verify()
		assertNotNull(followers.findById(1003).get().quietSince)
	}

	@Test
	fun `an empty feed finishes without marking anyone`() {
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1"))).andRespond(json("feed_empty.json"))

		val out = assertIs<StepOutcome.Finished>(handler.step(ctx(prepareLong().cursor)))

		assertEquals(0, out.doneDelta)
		assertEquals("动态流中没有视频，未标记长期未更新的人", out.message)
		assertTrue(followers.findAll().all { it.quietSince == null })
	}

	@Test
	fun `risk control propagates and nothing is marked`() {
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1")))
			.andRespond(withSuccess("""{"code":-352,"message":"risk"}""", MediaType.APPLICATION_JSON))

		assertFailsWith<RiskControlException> { handler.step(ctx(prepareLong().cursor)) }
		assertNull(followers.findById(1003).get().quietSince)
	}

	@Test
	fun `stops at the 200 page cap without marking`() {
		server.expect(manyTimes(), requestTo(org.hamcrest.Matchers.containsString("feed/all")))
			.andRespond(json("feed_page1.json"))

		var cursor = prepareLong().cursor
		var pages = 0
		var outcome: StepOutcome
		do {
			outcome = handler.step(ctx(cursor))
			pages++
			if (outcome is StepOutcome.Progress) cursor = outcome.cursor
		} while (outcome is StepOutcome.Progress)

		assertEquals(200, pages)
		val finished = assertIs<StepOutcome.Finished>(outcome)
		assertTrue(finished.message.orEmpty().contains("已达到 200 页上限，未标记长期未更新的人"))
		assertNull(followers.findById(1003).get().quietSince)
		assertEquals(2, followers.findAll().count { it.lastUploadAt != null })
	}

	@Test
	fun `a video older than the cutoff does not count as seen`() {
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1"))).andRespond(json("feed_page1.json"))
		val cutoff = 1760085000L
		val cursor = """{"offset":null,"page":1,"cutoff":$cutoff,"latest":{}}"""

		assertIs<StepOutcome.Finished>(handler.step(ctx(cursor)))

		assertNull(followers.findById(1001).get().quietSince)
		assertEquals(Instant.ofEpochSecond(cutoff), followers.findById(1002).get().quietSince)
	}

	@Test
	fun `hasMore with a blank offset ends early without marking`() {
		val body = Fixtures.load("feed_page1.json").replace("\"offset\": \"111111111111111111\"", "\"offset\": \"\"")
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1")))
			.andRespond(withSuccess(body, MediaType.APPLICATION_JSON))

		val out = assertIs<StepOutcome.Failed>(handler.step(ctx(prepareLong().cursor)))

		assertEquals("动态流分页异常，已提前结束", out.message)
		assertEquals(2, out.doneDelta)
		assertNull(followers.findById(1003).get().quietSince)
	}

	@Test
	fun `two empty pages in a row with hasMore end early without marking`() {
		val empty = """{"code":0,"message":"0","data":{"has_more":true,"offset":"5","items":[]}}"""
		server.expect(manyTimes(), requestTo(org.hamcrest.Matchers.containsString("feed/all")))
			.andRespond(withSuccess(empty, MediaType.APPLICATION_JSON))

		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepareLong().cursor)))
		val second = assertIs<StepOutcome.Failed>(handler.step(ctx(first.cursor)))

		assertEquals("动态流分页异常，已提前结束", second.message)
		assertNull(followers.findById(1003).get().quietSince)
	}

	@Test
	fun `a feed exhausted before the cutoff only marks people quiet since the oldest item seen`() {
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1"))).andRespond(json("feed_page2.json"))
		val oldestSeen = Instant.ofEpochSecond(1760000000) // the only item of feed_page2.json
		followers.save(followers.findById(1002).get().apply { lastUploadAt = oldestSeen.plusSeconds(50000) })
		followers.save(followers.findById(1003).get().apply { lastUploadAt = Instant.ofEpochSecond(1700000000) })
		followers.save(
			Follower(
				mid = 1004, uname = "u1004", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
				isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
				uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = Instant.ofEpochSecond(1600000000),
			),
		)
		val prepared = handler.prepare("""{"lookbackDays": 36500}""")

		val out = assertIs<StepOutcome.Finished>(handler.step(ctx(prepared.cursor)))

		assertEquals(
			"已获取 1 个视频（覆盖 1 位 UP 主）。B 站动态流只能回溯到 2025-10-09，更早的投稿需用「补全活跃度未知的人」查询",
			out.message,
		)
		assertNull(followers.findById(1001).get().quietSince) // seen in the feed
		assertNull(followers.findById(1002).get().quietSince) // not seen, but uploaded after the oldest item
		assertEquals(oldestSeen, followers.findById(1003).get().quietSince) // last upload before what the feed covers
		assertEquals(Instant.ofEpochSecond(1600000000), followers.findById(1004).get().quietSince) // keeps the earlier value
		// The recommended follow-up job (default targets) still covers everyone without a known upload.
		assertEquals(listOf(1004L), uploads.defaultTargets())
	}

	@Test
	fun `a feed exhausted after covering less than 3 days marks nobody`() {
		val recent = NOW.minus(java.time.Duration.ofDays(2)).epochSecond
		val body = Fixtures.load("feed_page2.json").replace("1760000000", recent.toString())
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1")))
			.andRespond(withSuccess(body, MediaType.APPLICATION_JSON))

		val out = assertIs<StepOutcome.Finished>(handler.step(ctx(prepareLong().cursor)))

		assertEquals(
			"已获取 1 个视频（覆盖 1 位 UP 主）。B 站动态流只覆盖到 2026-11-28，覆盖时间太短，未标记长期未更新的人，更早的投稿需用「补全活跃度未知的人」查询",
			out.message,
		)
		assertTrue(followers.findAll().all { it.quietSince == null })
	}

	@Test
	fun `a feed that runs out with only non-video items marks nobody`() {
		val body = """{"code":0,"message":"0","data":{"has_more":false,"offset":"","items":[
			{"id_str":"9","type":"DYNAMIC_TYPE_DRAW","modules":{"module_author":{"mid":1002,"pub_ts":1760090000}}}]}}"""
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1")))
			.andRespond(withSuccess(body, MediaType.APPLICATION_JSON))

		assertIs<StepOutcome.Finished>(handler.step(ctx(prepareLong().cursor)))

		assertTrue(followers.findAll().all { it.quietSince == null })
	}

	@Test
	fun `a page without has_more fails the job and marks nobody`() {
		val body = Fixtures.load("feed_page2.json").replace("\"has_more\": false,", "")
		check(!body.contains("has_more"))
		server.expect(requestTo(org.hamcrest.Matchers.containsString("page=1")))
			.andRespond(withSuccess(body, MediaType.APPLICATION_JSON))

		val out = assertIs<StepOutcome.Failed>(handler.step(ctx(prepareLong().cursor)))

		assertEquals("动态流返回异常（缺少 has_more），已停止", out.message)
		assertTrue(followers.findAll().all { it.quietSince == null })
	}

	@Test
	fun `prepare uses the setting by default and rejects bad params`() {
		val cursor = mapper.readTree(handler.prepare("{}").cursor)
		val expected = NOW.minusSeconds(180L * 86400).epochSecond
		assertTrue(cursor.get("cutoff").asLong() == expected)
		assertEquals(1, cursor.get("page").asInt())

		assertFailsWith<BadRequestException> { handler.prepare("""{"lookbackDays": 0}""") }
		assertFailsWith<BadRequestException> { handler.prepare("not json") }
	}

	companion object {
		private val NOW: Instant = Instant.parse("2026-11-30T00:00:00Z")
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
			registry.add("bili-follower.gate.min-interval") { "0s" }
		}
	}
}
