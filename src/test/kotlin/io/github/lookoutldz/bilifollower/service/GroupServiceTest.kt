package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliRelationApi
import io.github.lookoutldz.bilifollower.dto.GroupKind
import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.RiskControlException
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mockito.doThrow
import org.mockito.Mockito.never
import org.mockito.Mockito.reset
import org.mockito.Mockito.verify
import org.mockito.Mockito.verifyNoInteractions
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.nio.file.Files
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@SpringBootTest
class GroupServiceTest @Autowired constructor(
	private val service: GroupService,
	private val followers: FollowerRepository,
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
	private val pending: PendingUnfollowRepository,
) {

	@MockitoBean
	private lateinit var api: BilibiliRelationApi

	private val a = 1000L
	private val b = 1001L

	@BeforeEach
	fun reset() {
		reset(api)
		followerGroups.deleteAllInBatch()
		videos.deleteAll()
		pending.deleteAll()
		followers.deleteAllInBatch()
		groups.deleteAllInBatch()
		groups.saveAll(
			listOf(
				FollowGroup(0, "默认分组", 0, true),
				FollowGroup(-10, "特别关注", 0, true),
				FollowGroup(12, "游戏", 0, false),
				FollowGroup(13, "音乐", 0, false),
				FollowGroup(14, "学习", 0, false),
			),
		)
		followers.saveAll(listOf(follower(a), follower(b), follower(1002, deactivated = true)))
	}

	private fun follower(mid: Long, deactivated: Boolean = false) = Follower(
		mid = mid, uname = "u$mid", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
		isMutual = false, followedAt = null, isDeactivated = deactivated, lastUploadAt = null,
		uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = null,
	)

	private fun relate(mid: Long, vararg tags: Long) = followerGroups.saveAll(tags.map { FollowerGroup(mid, it) })

	private fun tagsOf(mid: Long) = followerGroups.findByMidIn(listOf(mid)).map { it.tagId }.toSet()

	@Test
	fun moveKeepsSpecialFollow() {
		relate(a, 12, 13, -10)
		relate(b, 12)

		val result = service.move(14, listOf(a, b))

		verify(api).setUserTags(listOf(a), listOf(-10, 14))
		verify(api).setUserTags(listOf(b), listOf(14))
		assertEquals(listOf(a, b), result.succeeded)
		assertTrue(result.failed.isEmpty())
		assertNull(result.error)
		assertEquals(setOf(14L, -10L), tagsOf(a))
		assertEquals(setOf(14L), tagsOf(b))
	}

	@Test
	fun addKeepsExisting() {
		relate(a, 12)

		val result = service.add(14, listOf(a))

		verify(api).copyUsers(listOf(a), listOf(14))
		assertEquals(listOf(a), result.succeeded)
		assertEquals(setOf(12L, 14L), tagsOf(a))
	}

	@Test
	fun addToSpecialFollowIsAllowed() {
		relate(a, 12)
		service.add(-10, listOf(a))
		verify(api).copyUsers(listOf(a), listOf(-10))
		assertEquals(setOf(12L, -10L), tagsOf(a))
	}

	@Test
	fun removeToDefault() {
		relate(a, 12)

		val result = service.remove(12, listOf(a))

		verify(api).setUserTags(listOf(a), listOf(0))
		assertEquals(listOf(a), result.succeeded)
		assertTrue(tagsOf(a).isEmpty())
	}

	@Test
	fun removeKeepsOtherGroups() {
		relate(a, 12, 13)
		service.remove(12, listOf(a))
		verify(api).setUserTags(listOf(a), listOf(13))
		assertEquals(setOf(13L), tagsOf(a))
	}

	@Test
	fun partialFailureKeepsLocalConsistent() {
		relate(a, 12, -10)
		relate(b, 12)
		doThrow(RiskControlException(-412)).`when`(api).setUserTags(listOf(b), listOf(14))

		val result = service.move(14, listOf(a, b))

		assertEquals(listOf(a), result.succeeded)
		assertEquals(listOf(b), result.failed)
		assertEquals("RISK_CONTROL", result.error?.code)
		assertEquals(setOf(14L, -10L), tagsOf(a))
		assertEquals(setOf(12L), tagsOf(b))
	}

	@Test
	fun stopsAfterFirstFailedBatch() {
		relate(a, 12, -10)
		relate(b, 12)
		doThrow(RiskControlException(-412)).`when`(api).setUserTags(listOf(a), listOf(-10, 14))

		val result = service.move(14, listOf(a, b))

		assertTrue(result.succeeded.isEmpty())
		assertEquals(listOf(a, b), result.failed)
		verify(api, never()).setUserTags(listOf(b), listOf(14))
		assertEquals(setOf(12L, -10L), tagsOf(a))
	}

	/** Arguments of every call to [method] on the mocked API, in call order. */
	private fun calls(method: String): List<List<Any?>> =
		org.mockito.Mockito.mockingDetails(api).invocations.filter { it.method.name == method }.map { it.arguments.toList() }

	@Test
	fun identicalTagSetsInDifferentOrderShareOneRequest() {
		relate(a, 13, -10, 12)
		relate(b, -10, 12, 13)

		val result = service.remove(12, listOf(a, b))

		assertEquals(listOf(listOf<Any?>(listOf(a, b), listOf(-10L, 13L))), calls("setUserTags"))
		assertEquals(listOf(a, b), result.succeeded)
		assertEquals(setOf(13L, -10L), tagsOf(a))
		assertEquals(setOf(13L, -10L), tagsOf(b))
	}

	@Test
	fun largeBatchesAreSplitIntoRequestsOfAtMostFifty() {
		val mids = (5000L until 5120L).toList()
		followers.saveAll(mids.map { follower(it) })

		val result = service.add(14, mids)

		val sent = calls("copyUsers")
		assertEquals(listOf(50, 50, 20), sent.map { (it[0] as List<*>).size })
		assertTrue(sent.all { it[1] == listOf(14L) })
		assertEquals(mids, sent.flatMap { it[0] as List<*> })
		assertEquals(mids, result.succeeded)
	}

	@Test
	fun failedChunkStopsRemainingChunks() {
		val mids = (5000L until 5120L).toList()
		followers.saveAll(mids.map { follower(it) })
		doThrow(RiskControlException(-412)).`when`(api).copyUsers(mids.subList(50, 100), listOf(14))

		val result = service.add(14, mids)

		assertEquals(2, calls("copyUsers").size)
		assertEquals(mids.subList(0, 50), result.succeeded)
		assertEquals(mids.subList(50, 120), result.failed)
		assertEquals("RISK_CONTROL", result.error?.code)
	}

	@Test
	fun rejectsSpecialGroupOps() {
		relate(a, 12)
		assertFailsWith<BadRequestException> { service.rename(0, "x") }
		assertFailsWith<BadRequestException> { service.rename(-10, "x") }
		assertFailsWith<BadRequestException> { service.delete(0) }
		assertFailsWith<BadRequestException> { service.delete(-10) }
		assertFailsWith<BadRequestException> { service.move(0, listOf(a)) }
		assertFailsWith<BadRequestException> { service.move(-10, listOf(a)) }
		assertFailsWith<BadRequestException> { service.add(0, listOf(a)) }
		assertFailsWith<BadRequestException> { service.remove(-10, listOf(a)) }
		assertFailsWith<BadRequestException> { service.move(999, listOf(a)) }
		verifyNoInteractions(api)
	}

	@Test
	fun rejectsUnknownMidsBeforeNetwork() {
		assertFailsWith<BadRequestException> { service.move(14, listOf(a, 777)) }
		verifyNoInteractions(api)
	}

	@Test
	fun rejectsBadNames() {
		assertFailsWith<BadRequestException> { service.create("") }
		assertFailsWith<BadRequestException> { service.create("   ") }
		assertFailsWith<BadRequestException> { service.create("a".repeat(17)) }
		assertFailsWith<BadRequestException> { service.create("游戏") }
		assertFailsWith<BadRequestException> { service.rename(13, "游戏") }
		verifyNoInteractions(api)
	}

	@Test
	fun createRenameDelete() {
		`when`(api.createTag("新组")).thenReturn(50L)

		val created = service.create("  新组 ")
		assertEquals(50L, created.tagId)
		assertEquals("新组", groups.findById(50).get().name)

		service.rename(50, "改名")
		verify(api).renameTag(50, "改名")
		assertEquals("改名", groups.findById(50).get().name)

		relate(a, 50, 12)
		service.delete(50)
		verify(api).deleteTag(50)
		assertTrue(groups.findById(50).isEmpty)
		assertEquals(setOf(12L), tagsOf(a))
	}

	@Test
	fun listComputesCountsAndOrder() {
		relate(a, 12, -10)
		relate(b, 13)
		pending.save(PendingUnfollow(b, Instant.EPOCH, null))

		val list = service.list()

		assertEquals(
			listOf(GroupKind.ALL, GroupKind.UNGROUPED, GroupKind.SPECIAL_FOLLOW, GroupKind.CUSTOM, GroupKind.CUSTOM,
				GroupKind.CUSTOM, GroupKind.DEACTIVATED, GroupKind.PENDING),
			list.map { it.kind },
		)
		assertEquals(listOf(3, 1, 1), list.take(3).map { it.count })
		val custom = list.filter { it.kind == GroupKind.CUSTOM }
		assertEquals(custom.map { it.name }, custom.map { it.name }.sorted())
		assertEquals(1, custom.first { it.tagId == 12L }.count)
		assertEquals(0, custom.first { it.tagId == 14L }.count)
		assertEquals(1, list.first { it.kind == GroupKind.DEACTIVATED }.count)
		assertEquals(1, list.first { it.kind == GroupKind.PENDING }.count)
		assertNotNull(list.first { it.kind == GroupKind.SPECIAL_FOLLOW }.tagId)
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
