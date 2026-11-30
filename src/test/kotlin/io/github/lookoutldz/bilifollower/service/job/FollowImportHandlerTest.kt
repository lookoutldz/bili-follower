package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.service.SettingsService
import io.github.lookoutldz.bilifollower.support.MockBilibiliConfig
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import java.nio.file.Files
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

@SpringBootTest
@Import(MockBilibiliConfig::class)
class FollowImportHandlerTest @Autowired constructor(
	private val handler: FollowImportHandler,
	private val server: MockRestServiceServer,
	private val store: CredentialStore,
	private val followers: FollowerRepository,
	private val settings: SettingsService,
	private val gate: BilibiliGate,
) {

	@BeforeEach
	fun reset() {
		server.reset()
		gate.resumeManually()
		followers.deleteAll()
		store.clear()
		store.save(mapOf("SESSDATA" to "s", "bili_jct" to "j"))
	}

	@AfterEach
	fun restoreSettings() {
		settings.update(AppSettings())
	}

	private fun follower(mid: Long) {
		followers.save(
			Follower(
				mid = mid, uname = "u$mid", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
				isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
				uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = null,
			),
		)
	}

	private fun ok() = withSuccess("""{"code":0,"message":"0"}""", MediaType.APPLICATION_JSON)

	private fun code(code: Int): ResponseCreator =
		withSuccess("""{"code":$code,"message":"m"}""", MediaType.APPLICATION_JSON)

	private fun expectFollow(mid: Long, response: ResponseCreator) {
		server.expect(requestTo(containsString("x/relation/modify")))
			.andExpect(content().string(allOf(containsString("fid=$mid"), containsString("act=1"), containsString("csrf=j"))))
			.andRespond(response)
	}

	private fun ctx(cursor: String?) = JobContext(1, "{}", cursor)

	@Test
	fun `follows each person with act 1 and never writes follower`() {
		expectFollow(11, ok())
		expectFollow(12, ok())
		val prepared = handler.prepare("""{"mids":[11,12]}""")
		assertEquals(2, prepared.total)

		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		assertEquals(1, first.doneDelta)
		val second = assertIs<StepOutcome.Finished>(handler.step(ctx(first.cursor)))

		assertEquals("已关注 2 人，完成后请点「同步」", second.message)
		assertEquals(1, second.doneDelta)
		server.verify()
		assertEquals(0, followers.count())
	}

	@Test
	fun `prepare dedupes and drops people already followed locally`() {
		follower(1)

		val prepared = handler.prepare("""{"mids":[1,2,2,3]}""")

		assertEquals(2, prepared.total)
		assertTrue(checkNotNull(prepared.message).contains("1 人已关注"), prepared.message)
	}

	@Test
	fun `prepare rejects when nobody is left, or params are bad`() {
		follower(1)

		assertEquals("没有需要关注的人", assertFailsWith<BadRequestException> { handler.prepare("""{"mids":[1]}""") }.message)
		assertEquals("没有需要关注的人", assertFailsWith<BadRequestException> { handler.prepare("""{"mids":[]}""") }.message)
		assertEquals("缺少 mids", assertFailsWith<BadRequestException> { handler.prepare("{}") }.message)
		assertFailsWith<BadRequestException> { handler.prepare("not json") }
		assertFailsWith<BadRequestException> { handler.prepare("""{"mids":[0]}""") }
		assertFailsWith<BadRequestException> { handler.prepare("""{"mids":[${(1..501).joinToString(",")}]}""") }
	}

	@Test
	fun `the cap truncates and the message says how many remain`() {
		settings.update(AppSettings(relationWriteCap = 2))
		expectFollow(1, ok())
		expectFollow(2, ok())

		val prepared = handler.prepare("""{"mids":[1,2,3]}""")

		assertEquals(2, prepared.total)
		assertEquals("本次最多关注 2 人，剩余 1 人未处理", prepared.message)
		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		assertEquals(null, first.message)
		val second = assertIs<StepOutcome.Finished>(handler.step(ctx(first.cursor)))
		assertEquals(null, second.message)
		server.verify()
	}

	@Test
	fun `a person followed locally in the meantime is skipped without a request`() {
		expectFollow(2, ok())
		val prepared = handler.prepare("""{"mids":[1,2]}""")
		follower(1)

		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		val second = assertIs<StepOutcome.Finished>(handler.step(ctx(first.cursor)))

		assertEquals(1, first.doneDelta)
		assertEquals("已关注 1 人，完成后请点「同步」", second.message)
		server.verify()
	}

	@Test
	fun `already-following code counts as done, other business errors fail that person and continue`() {
		expectFollow(1, code(22014))
		expectFollow(2, code(22009))
		expectFollow(3, ok())
		val prepared = handler.prepare("""{"mids":[1,2,3]}""")

		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		assertEquals(1, first.doneDelta)
		assertEquals(0, first.failedDelta)
		val second = assertIs<StepOutcome.Progress>(handler.step(ctx(first.cursor)))
		assertEquals(0, second.doneDelta)
		assertEquals(1, second.failedDelta)
		val third = assertIs<StepOutcome.Finished>(handler.step(ctx(second.cursor)))

		assertEquals("已关注 2 人，完成后请点「同步」，失败 1 人", third.message)
		server.verify()
	}

	@Test
	fun `five failures in a row stop the job with the last Bilibili message`() {
		for (mid in 1L..5L) expectFollow(mid, code(22120))
		var cursor = handler.prepare("""{"mids":[1,2,3,4,5,6]}""").cursor
		repeat(4) {
			val out = assertIs<StepOutcome.Progress>(handler.step(ctx(cursor)))
			assertEquals(1, out.failedDelta)
			cursor = out.cursor
		}

		val stopped = assertIs<StepOutcome.Failed>(handler.step(ctx(cursor)))

		assertEquals("连续 5 人失败，已停止：m", stopped.message)
		assertEquals(1, stopped.failedDelta)
		assertEquals(0, stopped.doneDelta)
		server.verify()
	}

	@Test
	fun `a success or a skip resets the run of failures`() {
		for (mid in 1L..4L) expectFollow(mid, code(22120))
		expectFollow(5, ok())
		for (mid in 6L..9L) expectFollow(mid, code(22120))
		for (mid in 11L..14L) expectFollow(mid, code(22120))
		val prepared = handler.prepare("""{"mids":[1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]}""")
		follower(10)
		var cursor = prepared.cursor
		repeat(14) { cursor = assertIs<StepOutcome.Progress>(handler.step(ctx(cursor))).cursor }

		server.verify()
	}

	@Test
	fun `risk control propagates`() {
		expectFollow(1, code(-352))

		assertFailsWith<RiskControlException> { handler.step(ctx(handler.prepare("""{"mids":[1]}""").cursor)) }
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
			registry.add("bili-follower.gate.min-interval") { "0s" }
		}
	}
}
