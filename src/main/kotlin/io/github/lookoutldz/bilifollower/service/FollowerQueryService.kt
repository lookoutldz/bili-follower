package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.dto.FollowerCardResponse
import io.github.lookoutldz.bilifollower.dto.FollowerQuery
import io.github.lookoutldz.bilifollower.dto.PageResponse
import io.github.lookoutldz.bilifollower.dto.VideoBrief
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.enumeration.FollowerScope
import io.github.lookoutldz.bilifollower.enumeration.FollowerSort
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** Filtered, sorted and paged following list. The data set is one person's followings, so filtering is in memory. */
@Service
class FollowerQueryService(
	private val followers: FollowerRepository,
	private val followerGroups: FollowerGroupRepository,
	private val pending: PendingUnfollowRepository,
	private val videos: VideoRepository,
	private val clock: Clock,
) {

	fun query(query: FollowerQuery): PageResponse<FollowerCardResponse> {
		validate(query)
		val relations = followerGroups.findAll()
		val pendingMids = pending.findAll().mapTo(HashSet()) { it.mid }
		val tagMembers = relations.filter { it.tagId == query.tagId }.mapTo(HashSet()) { it.mid }
		val ctx = Context(GroupRules.midsInCustomGroups(relations), tagMembers, pendingMids)
		val matching = followers.findAll().filter { matches(it, query, ctx) }
			.sortedWith(comparator(query.sort))
		val from = (query.page - 1).toLong() * query.size
		val pageItems = if (from >= matching.size) emptyList() else matching.drop(from.toInt()).take(query.size)
		return PageResponse(cards(pageItems, pendingMids, RECENT_VIDEOS_LIST), query.page, query.size, matching.size.toLong())
	}

	fun get(mid: Long): FollowerCardResponse {
		val follower = followers.findById(mid).orElseThrow { BadRequestException("关注不存在") }
		val pendingMids = if (pending.existsById(mid)) setOf(mid) else emptySet()
		return cards(listOf(follower), pendingMids, RECENT_VIDEOS_DETAIL).single()
	}

	private fun validate(query: FollowerQuery) {
		if (query.page < 1) throw BadRequestException("page 不能小于 1")
		if (query.size !in 1..MAX_SIZE) throw BadRequestException("size 需在 1 到 $MAX_SIZE 之间")
		if (query.scope == FollowerScope.GROUP && query.tagId == null) throw BadRequestException("scope 为 GROUP 时必须指定 tagId")
		if (query.inactiveMonths != null && query.inactiveMonths < 0) throw BadRequestException("inactiveMonths 不能为负数")
	}

	private class Context(val customMids: Set<Long>, val tagMembers: Set<Long>, val pendingMids: Set<Long>)

	private fun matches(f: Follower, query: FollowerQuery, ctx: Context): Boolean =
		scopeMatches(f, query.scope, ctx) &&
			(query.mutual == null || f.isMutual == query.mutual) &&
			(query.verified == null || (f.officialType >= 0) == query.verified) &&
			inactiveMatches(f, query.inactiveMonths) &&
			textMatches(f, query.q)

	private fun scopeMatches(f: Follower, scope: FollowerScope, ctx: Context): Boolean = when (scope) {
		FollowerScope.ALL -> true
		FollowerScope.UNGROUPED -> f.mid !in ctx.customMids
		FollowerScope.GROUP -> f.mid in ctx.tagMembers
		FollowerScope.DEACTIVATED -> f.isDeactivated
		FollowerScope.PENDING -> f.mid in ctx.pendingMids
	}

	private fun inactiveMatches(f: Follower, months: Int?): Boolean {
		if (months == null) return true
		val threshold = clock.instant().atZone(ZoneOffset.UTC).minusMonths(months.toLong()).toInstant()
		val last = f.lastUploadAt
		val quiet = f.quietSince
		// Known uploads decide; otherwise a confirmed-quiet person counts. Both null is "unknown" and never matches.
		return if (last != null) last < threshold else quiet != null && quiet <= threshold
	}

	private fun textMatches(f: Follower, q: String?): Boolean {
		val needle = q?.trim().orEmpty()
		if (needle.isEmpty()) return true
		return f.uname.contains(needle, ignoreCase = true) || f.sign.contains(needle, ignoreCase = true)
	}

	private fun comparator(sort: FollowerSort): Comparator<Follower> {
		val byMid = compareBy<Follower> { it.mid }
		return when (sort) {
			FollowerSort.FOLLOWED_DESC -> compareByDescending<Follower, Instant?>(nullsFirst()) { it.followedAt }
			FollowerSort.FOLLOWED_ASC -> compareBy<Follower, Instant?>(nullsLast()) { it.followedAt }
			// Known uploads first (newest first), then people only known to be quiet (most recent first), unknown last.
			FollowerSort.LAST_UPLOAD_DESC -> compareBy<Follower> {
				when {
					it.lastUploadAt != null -> 0
					it.quietSince != null -> 1
					else -> 2
				}
			}.thenByDescending { it.lastUploadAt ?: it.quietSince }
			FollowerSort.NAME_ASC -> compareBy<Follower, String>(String.CASE_INSENSITIVE_ORDER) { it.uname }
		}.then(byMid)
	}

	/** Builds cards with one relation query and one video query for all given followers. */
	fun cards(list: List<Follower>, pendingMids: Set<Long>, videoLimit: Int): List<FollowerCardResponse> {
		if (list.isEmpty()) return emptyList()
		val mids = list.map { it.mid }
		val tagsByMid = followerGroups.findByMidIn(mids).groupBy({ it.mid }, { it.tagId })
		val videosByMid = videos.findByMidIn(mids).groupBy { it.mid }
		return list.map { f ->
			val tags = tagsByMid[f.mid].orEmpty().sorted()
			val recent = videosByMid[f.mid].orEmpty().sortedByDescending { it.pubAt }.take(videoLimit)
				.map { VideoBrief(it.bvid, it.title, it.cover, it.pubAt) }
			FollowerCardResponse(
				mid = f.mid, uname = f.uname, face = f.face, sign = f.sign, officialDesc = f.officialDesc,
				isMutual = f.isMutual, isDeactivated = f.isDeactivated,
				isSpecial = GroupRules.SPECIAL_FOLLOW_ID in tags, isPending = f.mid in pendingMids,
				followedAt = f.followedAt, lastUploadAt = f.lastUploadAt, quietSince = f.quietSince, tagIds = tags, recentVideos = recent,
			)
		}
	}

	private companion object {
		const val MAX_SIZE = 200
		const val RECENT_VIDEOS_LIST = 3
		const val RECENT_VIDEOS_DETAIL = 10
	}
}
