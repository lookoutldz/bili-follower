package io.github.lookoutldz.bilifollower.service.job

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliGate
import io.github.lookoutldz.bilifollower.component.bilibili.CredentialStore
import io.github.lookoutldz.bilifollower.dto.AppSettings
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import io.github.lookoutldz.bilifollower.entity.Video
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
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
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@SpringBootTest
@Import(MockBilibiliConfig::class)
class UnfollowHandlerTest @Autowired constructor(
	private val handler: UnfollowHandler,
	private val server: MockRestServiceServer,
	private val store: CredentialStore,
	private val followers: FollowerRepository,
	private val videos: VideoRepository,
	private val followerGroups: FollowerGroupRepository,
	private val groups: FollowGroupRepository,
	private val pending: PendingUnfollowRepository,
	private val settings: SettingsService,
	private val gate: BilibiliGate,
) {

	@BeforeEach
	fun reset() {
		server.reset()
		gate.resumeManually()
		pending.deleteAll()
		followerGroups.deleteAll()
		videos.deleteAll()
		followers.deleteAll()
		groups.deleteAll()
		groups.save(FollowGroup(7, "g", 0, false))
		store.clear()
		store.save(mapOf("SESSDATA" to "s", "bili_jct" to "j"))
		for ((i, mid) in listOf(1001L, 1002L, 1003L).withIndex()) {
			follower(mid)
			pending.save(PendingUnfollow(mid, Instant.EPOCH.plusSeconds(i.toLong()), null))
		}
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
		videos.save(Video("BV$mid", mid, "t", "", Instant.EPOCH, 1, VideoSource.UPLOADS))
		followerGroups.save(FollowerGroup(mid, 7))
	}

	private fun ok() = withSuccess("""{"code":0,"message":"0"}""", MediaType.APPLICATION_JSON)

	private fun code(code: Int): ResponseCreator =
		withSuccess("""{"code":$code,"message":"m"}""", MediaType.APPLICATION_JSON)

	private fun expectModify(mid: Long, response: ResponseCreator) {
		server.expect(requestTo(containsString("x/relation/modify")))
			.andExpect(content().string(allOf(containsString("fid=$mid"), containsString("act=2"), containsString("csrf=j"))))
			.andRespond(response)
	}

	private fun ctx(cursor: String?) = JobContext(1, "{}", cursor)

	private fun gone(mid: Long) =
		!followers.existsById(mid) && !pending.existsById(mid) && videos.findByMidIn(listOf(mid)).isEmpty() &&
			followerGroups.findByMidIn(listOf(mid)).isEmpty()

	@Test
	fun `unfollows three people in order and deletes their local records`() {
		expectModify(1001, ok())
		expectModify(1002, ok())
		expectModify(1003, ok())

		val prepared = handler.prepare("{}")
		assertEquals(3, prepared.total)
		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		assertEquals(1, first.doneDelta)
		val second = assertIs<StepOutcome.Progress>(handler.step(ctx(first.cursor)))
		val third = assertIs<StepOutcome.Finished>(handler.step(ctx(second.cursor)))

		assertEquals(1, third.doneDelta)
		assertEquals("已取关 3 人", third.message)
		server.verify()
		assertTrue(listOf(1001L, 1002L, 1003L).all(::gone))
	}

	@Test
	fun `a person removed from the list after the job started is skipped without a request`() {
		expectModify(1001, ok())
		expectModify(1003, ok())
		val prepared = handler.prepare("{}")
		pending.deleteById(1002)

		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		val second = assertIs<StepOutcome.Progress>(handler.step(ctx(first.cursor)))
		assertEquals(1, second.doneDelta)
		assertEquals(0, second.failedDelta)
		val third = assertIs<StepOutcome.Finished>(handler.step(ctx(second.cursor)))

		server.verify()
		assertTrue(followers.existsById(1002), "the skipped person is still followed")
		assertEquals("已取关 2 人", third.message)
	}

	@Test
	fun `already-not-following codes count as done and delete the local record`() {
		expectModify(1001, code(22104))
		expectModify(1002, code(22105))
		val prepared = handler.prepare("""{"mids":[1001,1002]}""")

		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		val second = assertIs<StepOutcome.Finished>(handler.step(ctx(first.cursor)))

		assertEquals(1, first.doneDelta)
		assertEquals(0, first.failedDelta)
		assertEquals(1, second.doneDelta)
		assertTrue(gone(1001) && gone(1002))
		assertTrue(followers.existsById(1003))
	}

	@Test
	fun `another business error fails that person, keeps them listed and continues`() {
		expectModify(1001, ok())
		expectModify(1002, code(22009))
		expectModify(1003, ok())
		val prepared = handler.prepare("{}")

		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		val second = assertIs<StepOutcome.Progress>(handler.step(ctx(first.cursor)))
		assertEquals(0, second.doneDelta)
		assertEquals(1, second.failedDelta)
		val third = assertIs<StepOutcome.Finished>(handler.step(ctx(second.cursor)))

		assertEquals("已取关 2 人，失败 1 人", third.message)
		assertTrue(pending.existsById(1002))
		assertTrue(followers.existsById(1002))
		assertTrue(gone(1001) && gone(1003))
		server.verify()
	}

	@Test
	fun `five failures in a row stop the job and keep everyone listed`() {
		for ((i, mid) in listOf(1004L, 1005L, 1006L).withIndex()) {
			follower(mid)
			pending.save(PendingUnfollow(mid, Instant.EPOCH.plusSeconds(10L + i), null))
		}
		for (mid in 1001L..1005L) expectModify(mid, code(-111))
		var cursor = handler.prepare("{}").cursor
		repeat(4) { cursor = assertIs<StepOutcome.Progress>(handler.step(ctx(cursor))).cursor }

		val stopped = assertIs<StepOutcome.Failed>(handler.step(ctx(cursor)))

		assertEquals("连续 5 人失败，已停止：m", stopped.message)
		assertEquals(1, stopped.failedDelta)
		server.verify()
		assertTrue((1001L..1006L).all { pending.existsById(it) })
	}

	@Test
	fun `risk control propagates and the person is not deleted`() {
		expectModify(1001, code(-352))

		assertFailsWith<RiskControlException> { handler.step(ctx(handler.prepare("{}").cursor)) }

		assertTrue(followers.existsById(1001))
		assertTrue(pending.existsById(1001))
		assertFalse(gone(1001))
	}

	@Test
	fun `the cap limits the job and the message says how many remain`() {
		settings.update(AppSettings(relationWriteCap = 2))
		expectModify(1001, ok())
		expectModify(1002, ok())

		val prepared = handler.prepare("{}")

		assertEquals(2, prepared.total)
		assertEquals("本次最多取关 2 人，剩余 1 人留在清单中", prepared.message)
		val first = assertIs<StepOutcome.Progress>(handler.step(ctx(prepared.cursor)))
		assertEquals(null, first.message)
		val second = assertIs<StepOutcome.Finished>(handler.step(ctx(first.cursor)))
		assertEquals(null, second.message)
		server.verify()
		assertTrue(pending.existsById(1003))
	}

	@Test
	fun `requested mids are limited to people still listed, oldest first`() {
		pending.deleteById(1002)

		val prepared = handler.prepare("""{"mids":[1003,1002,1001,1003]}""")

		assertEquals(2, prepared.total)
		assertEquals(null, prepared.message?.takeIf { it.startsWith("本次最多") })
	}

	@Test
	fun `explicit mids keep only people still listed, oldest first, then the cap`() {
		follower(1004)
		pending.save(PendingUnfollow(1004, Instant.EPOCH.plusSeconds(10), null))
		pending.deleteById(1002)
		settings.update(AppSettings(relationWriteCap = 2))

		val prepared = handler.prepare("""{"mids":[1004,1003,1002,1001]}""")

		assertEquals(2, prepared.total)
		assertTrue(checkNotNull(prepared.cursor).contains(""""mids":[1001,1003]"""), prepared.cursor)
		assertEquals("本次最多取关 2 人，剩余 1 人留在清单中", prepared.message)
	}

	@Test
	fun `an empty list is rejected`() {
		pending.deleteAll()

		val e = assertFailsWith<BadRequestException> { handler.prepare("{}") }

		assertEquals("待取关清单为空", e.message)
		assertFailsWith<BadRequestException> { handler.prepare("not json") }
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
