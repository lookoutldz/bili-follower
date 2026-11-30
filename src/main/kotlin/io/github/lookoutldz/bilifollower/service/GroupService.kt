package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliRelationApi
import io.github.lookoutldz.bilifollower.dto.ErrorResponse
import io.github.lookoutldz.bilifollower.dto.GroupKind
import io.github.lookoutldz.bilifollower.dto.GroupMembersResult
import io.github.lookoutldz.bilifollower.dto.GroupResponse
import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.exception.ErrorResponses
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.service.GroupRules.DEFAULT_TAG_ID
import io.github.lookoutldz.bilifollower.service.GroupRules.SPECIAL_FOLLOW_ID
import io.github.lookoutldz.bilifollower.service.GroupRules.SPECIAL_IDS
import org.springframework.stereotype.Service

/** Group management and membership changes. Network first, then a short local write per batch. */
@Service
class GroupService(
	private val relationApi: BilibiliRelationApi,
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
	private val followers: FollowerRepository,
	private val pending: PendingUnfollowRepository,
	private val persister: GroupPersister,
	private val errors: ErrorResponses,
) {

	fun list(): List<GroupResponse> {
		val allFollowers = followers.findAll()
		val relations = followerGroups.findAll()
		val countByTag = relations.groupingBy { it.tagId }.eachCount()
		val customMidsOfFollowers = GroupRules.midsInCustomGroups(relations)
		val allGroups = groups.findAll()

		val result = mutableListOf(
			GroupResponse(GroupKind.ALL, null, "全部关注", allFollowers.size),
			GroupResponse(GroupKind.UNGROUPED, null, "未分组", allFollowers.count { it.mid !in customMidsOfFollowers }),
			GroupResponse(
				GroupKind.SPECIAL_FOLLOW, SPECIAL_FOLLOW_ID,
				allGroups.firstOrNull { it.tagId == SPECIAL_FOLLOW_ID }?.name ?: "特别关注",
				countByTag[SPECIAL_FOLLOW_ID] ?: 0,
			),
		)
		allGroups.filter { !it.isSpecial && it.tagId !in SPECIAL_IDS }.sortedBy { it.name }
			.mapTo(result) { GroupResponse(GroupKind.CUSTOM, it.tagId, it.name, countByTag[it.tagId] ?: 0) }
		result += GroupResponse(GroupKind.DEACTIVATED, null, "已注销", allFollowers.count { it.isDeactivated })
		result += GroupResponse(GroupKind.PENDING, null, "待取关", pending.count().toInt())
		return result
	}

	fun create(name: String): GroupResponse {
		val trimmed = validName(name, null)
		val tagId = relationApi.createTag(trimmed)
		persister.createGroup(tagId, trimmed)
		return GroupResponse(GroupKind.CUSTOM, tagId, trimmed, 0)
	}

	fun rename(tagId: Long, name: String): GroupResponse {
		customGroup(tagId)
		val trimmed = validName(name, tagId)
		relationApi.renameTag(tagId, trimmed)
		persister.renameGroup(tagId, trimmed)
		return GroupResponse(GroupKind.CUSTOM, tagId, trimmed, followerGroups.findAll().count { it.tagId == tagId })
	}

	fun delete(tagId: Long) {
		customGroup(tagId)
		relationApi.deleteTag(tagId)
		persister.deleteGroup(tagId)
	}

	fun move(targetTagId: Long, mids: List<Long>): GroupMembersResult {
		customGroup(targetTagId)
		val distinct = knownMids(mids)
		val current = currentTags(distinct)
		val plan = distinct.map { mid ->
			val keep = if (SPECIAL_FOLLOW_ID in current.getValue(mid)) listOf(SPECIAL_FOLLOW_ID) else emptyList()
			mid to (listOf(targetTagId) + keep)
		}
		return apply(plan, replace = true)
	}

	fun add(targetTagId: Long, mids: List<Long>): GroupMembersResult {
		if (targetTagId != SPECIAL_FOLLOW_ID) customGroup(targetTagId)
		val distinct = knownMids(mids)
		return apply(distinct.map { it to listOf(targetTagId) }, replace = false)
	}

	fun remove(tagId: Long, mids: List<Long>): GroupMembersResult {
		customGroup(tagId)
		val distinct = knownMids(mids)
		val current = currentTags(distinct)
		val members = distinct.filter { tagId in current.getValue(it) }
		val plan = members.map { mid -> mid to (current.getValue(mid) - tagId - DEFAULT_TAG_ID).toList() }
		val result = apply(plan, replace = true)
		// Mids that were not in the group need no change and count as done.
		return result.copy(succeeded = result.succeeded + (distinct - members.toSet()))
	}

	/**
	 * Applies the plan (mid -> target tag ids) in batches: mids with the same tag set share requests of at most
	 * [MAX_FIDS_PER_REQUEST] fids. Each batch is applied remotely, then locally in its own transaction. The first failed
	 * batch stops processing; its mids and all remaining ones are reported as failed.
	 */
	private fun apply(plan: List<Pair<Long, List<Long>>>, replace: Boolean): GroupMembersResult {
		val batches = plan.groupBy({ it.second.distinct().sorted() }, { it.first })
			.flatMap { (tagIds, mids) -> mids.chunked(MAX_FIDS_PER_REQUEST).map { tagIds to it } }
		val succeeded = mutableListOf<Long>()
		val failed = mutableListOf<Long>()
		var error: ErrorResponse? = null
		for ((tagIds, mids) in batches) {
			if (error != null) {
				failed += mids
				continue
			}
			try {
				if (replace) relationApi.setUserTags(mids, tagIds.ifEmpty { listOf(DEFAULT_TAG_ID) })
				else relationApi.copyUsers(mids, tagIds)
			} catch (e: Exception) {
				error = errors.forBilibili(e) ?: throw e
				failed += mids
				continue
			}
			persistBatch(tagIds, mids, replace)
			succeeded += mids
		}
		return GroupMembersResult(succeeded, failed, error)
	}

	private fun persistBatch(tagIds: List<Long>, mids: List<Long>, replace: Boolean) {
		val current = if (replace) emptyMap() else currentTags(mids)
		persister.replaceMemberships(mids.associateWith { (current[it].orEmpty() + tagIds).toSet() })
	}

	private fun currentTags(mids: List<Long>): Map<Long, Set<Long>> {
		val byMid = followerGroups.findByMidIn(mids).groupBy({ it.mid }, { it.tagId })
		return mids.associateWith { byMid[it].orEmpty().toSet() }
	}

	private fun knownMids(mids: List<Long>): List<Long> {
		val distinct = mids.distinct()
		if (distinct.isEmpty()) throw BadRequestException("没有指定关注的人")
		if (followers.findAllById(distinct).size != distinct.size) throw BadRequestException("请求中包含不在关注列表里的人")
		return distinct
	}

	private fun customGroup(tagId: Long): FollowGroup {
		if (tagId in SPECIAL_IDS) throw BadRequestException("不能这样修改默认分组或特别关注")
		return groups.findById(tagId).orElseThrow { BadRequestException("分组不存在") }
	}

	private fun validName(name: String, selfTagId: Long?): String {
		val trimmed = name.trim()
		if (trimmed.isEmpty() || trimmed.length > MAX_NAME_LENGTH) {
			throw BadRequestException("分组名需为 1 到 $MAX_NAME_LENGTH 个字符")
		}
		val duplicate = groups.findAll().any { !it.isSpecial && it.tagId != selfTagId && it.name == trimmed }
		if (duplicate) throw BadRequestException("已存在同名分组")
		return trimmed
	}

	private companion object {
		const val MAX_NAME_LENGTH = 16
		const val MAX_FIDS_PER_REQUEST = 50
	}
}
