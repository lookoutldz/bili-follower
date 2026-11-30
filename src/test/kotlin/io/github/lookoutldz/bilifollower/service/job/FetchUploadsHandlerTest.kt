package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.component.bilibili.NavWbiKeyProvider
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import io.github.lookoutldz.bilifollower.support.Fixtures
import io.github.lookoutldz.bilifollower.support.MockBilibiliConfig
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import tools.jackson.databind.ObjectMapper
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest
@Import(MockBilibiliConfig::class, FetchUploadsHandlerTest.FixedClockConfig::class)
class FetchUploadsHandlerTest @Autowired constructor(
	private val handler: FetchUploadsHandler,
	private val server: MockRestServiceServer,
	private val store: CredentialStore,
	private val followers: FollowerRepository,
	private val videos: VideoRepository,
	private val mapper: ObjectMapper,
	private val gate: BilibiliGate,
	private val keys: NavWbiKeyProvider,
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
		gate.resumeManually()
		keys.invalidate()
		videos.deleteAll()
		followers.deleteAll()
		store.clear()
		store.save(mapOf("SESSDATA" to "s", "bili_jct" to "j"))
		for (mid in listOf(1001L, 1002L, 1003L)) follower(mid)
	}

	private fun follower(mid: Long, checkedAt: Instant? = null) = followers.save(
		Follower(
			mid = mid, uname = "u$mid", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
			isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
			uploadsCheckedAt = checkedAt, syncedAt = Instant.EPOCH, quietSince = null,
		),
	)

	private fun expectNav() {
		server.expect(requestTo(containsString("web-interface/nav"))).andRespond(json("nav_wbi.json"))
	}

	private fun expectArc(mid: Long, response: org.springframework.test.web.client.ResponseCreator) {
		server.expect(requestTo(allOf(containsString("arc/search"), containsString("mid=$mid"))))
			.andRespond(response)
	}

	private fun ctx(cursor: String?) = JobContext(1, "{}", cursor)

	@Test
	fun `prepare uses explicit mids, de-duplicates and counts them`() {
		val prepared = handler.prepare("""{"mids":[1001,1002,1001]}""")
		assertEquals(2, prepared.total)
	}

	@Test
	fun `prepare defaults to unknown people not checked in 30 days`() {
		follower(1002, checkedAt = NOW.minus(1, ChronoUnit.DAYS))
		val prepared = handler.prepare("{}")
		assertEquals(2, prepared.total) // 1001 and 1003
	}

	@Test
	fun `prepare truncates to 500 people and says so`() {
		val mids = (1L..501L).joinToString(",")
		val prepared = handler.prepare("""{"mids":[$mids]}""")
		assertEquals(500, prepared.total)
		assertTrue(prepared.message.orEmpty().contains("500"))
	}

	@Test
	fun `prepare rejects a job with nobody to check`() {
		for (mid in listOf(1001L, 1002L, 1003L)) follower(mid, checkedAt = NOW.minus(1, ChronoUnit.DAYS))

		assertEquals("没有需要检查的人", assertFailsWith<BadRequestException> { handler.prepare("{}") }.message)
		assertEquals("没有需要检查的人", assertFailsWith<BadRequestException> { handler.prepare("""{"mids":[]}""") }.message)
	}

	@Test
	fun `five failures in a row stop the job`() {
		for (mid in listOf(1004L, 1005L)) follower(mid)
		expectNav()
		for (mid in 1001L..1005L) expectArc(mid, withSuccess("""{"code":-404,"message":"啥都木有"}""", MediaType.APPLICATION_JSON))
		var cursor = handler.prepare("""{"mids":[1001,1002,1003,1004,1005]}""").cursor
		repeat(4) { cursor = assertIs<StepOutcome.Progress>(handler.step(ctx(cursor))).cursor }

		val stopped = assertIs<StepOutcome.Failed>(handler.step(ctx(cursor)))

		assertEquals("连续 5 人失败，已停止：啥都木有", stopped.message)
		server.verify()
	}

	@Test
	fun `prepare rejects malformed params`() {
		assertFailsWith<BadRequestException> { handler.prepare("not json") }
	}

	@Test
	fun `steps one person at a time, a failing person counts as failed and the job continues`() {
		expectNav()
		expectArc(1001, json("arc_search.json"))
		expectArc(1002, withSuccess("""{"code":-404,"message":"user missing"}""", MediaType.APPLICATION_JSON))
		expectArc(1003, json("arc_search_empty.json"))

		val prepared = handler.prepare("""{"mids":[1001,1002,1003]}""")
		assertEquals(3, prepared.total)
		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		assertEquals(1, first.doneDelta)
		assertEquals(0, first.failedDelta)
		val second = assertIs<StepOutcome.Progress>(handler.step(ctx(first.cursor)))
		assertEquals(0, second.doneDelta)
		assertEquals(1, second.failedDelta)
		val third = assertIs<StepOutcome.Finished>(handler.step(ctx(second.cursor)))
		assertEquals(1, third.doneDelta)

		server.verify()
		assertEquals(3, videos.findAll().size)
		assertNotNull(followers.findById(1001).get().uploadsCheckedAt)
		assertEquals(null, followers.findById(1002).get().uploadsCheckedAt)
		assertNotNull(followers.findById(1003).get().quietSince)
	}

	@Test
	fun `the signed request carries w_rid and wts`() {
		expectNav()
		server.expect(requestTo(allOf(containsString("arc/search"), containsString("w_rid="), containsString("wts="))))
			.andRespond(json("arc_search_empty.json"))

		assertIs<StepOutcome.Finished>(handler.step(ctx(handler.prepare("""{"mids":[1001]}""").cursor)))

		server.verify()
	}

	@Test
	fun `a person no longer followed is skipped without a request`() {
		followers.deleteById(1001)

		val out = assertIs<StepOutcome.Finished>(handler.step(ctx(handler.prepare("""{"mids":[1001]}""").cursor)))

		assertEquals(1, out.doneDelta)
		server.verify() // no request expected
	}

	@Test
	fun `risk control propagates and leaves the person unchecked`() {
		expectNav()
		expectArc(1001, withSuccess("""{"code":-352,"message":"risk"}""", MediaType.APPLICATION_JSON))

		assertFailsWith<RiskControlException> { handler.step(ctx(handler.prepare("""{"mids":[1001]}""").cursor)) }

		assertEquals(null, followers.findById(1001).get().uploadsCheckedAt)
	}

	@Test
	fun `signature failure -403 invalidates the keys so the next call refetches nav`() {
		expectNav()
		expectArc(1001, withSuccess("""{"code":-403,"message":"bad sign"}""", MediaType.APPLICATION_JSON))
		expectNav()
		expectArc(1002, json("arc_search_empty.json"))

		val prepared = handler.prepare("""{"mids":[1001,1002]}""")
		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		assertEquals(1, first.failedDelta)
		assertIs<StepOutcome.Finished>(handler.step(ctx(first.cursor)))

		server.verify()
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
