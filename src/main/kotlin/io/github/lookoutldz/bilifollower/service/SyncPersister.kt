package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliFollowing
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliTag
import io.github.lookoutldz.bilifollower.dto.SyncResultResponse
import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.entity.Setting
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.repository.SettingRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant

/** Writes one fetched snapshot of followings and groups in a single transaction. Performs no network calls. */
@Component
class SyncPersister(
	private val followers: FollowerRepository,
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
	private val pendingUnfollows: PendingUnfollowRepository,
	private val settings: SettingRepository,
	private val clock: Clock,
) {

	@Transactional
	fun persist(tags: List<BiliTag>, followings: List<BiliFollowing>, complete: Boolean = true): SyncResultResponse {
		val now = clock.instant()
		val tagIds = tags.map { it.tagid }.toSet()
		val remoteMids = followings.map { it.mid }.toSet()

		val existing = followers.findAll().associateBy { it.mid }
		val removedMids = if (complete) existing.keys - remoteMids else emptySet()

		// Dependents first; foreign-key enforcement must not be relied upon.
		if (complete) {
			followerGroups.deleteAllInBatch()
		} else {
			// Incomplete snapshot: rebuild relations only for fetched mids, drop relations of vanished groups.
			followerGroups.deleteAllInBatch(followerGroups.findAll().filter { it.mid in remoteMids || it.tagId !in tagIds })
		}
		videos.deleteAllInBatch(videos.findAll().filter { it.mid in removedMids })
		pendingUnfollows.deleteAllInBatch(pendingUnfollows.findAll().filter { it.mid in removedMids })
		followers.deleteAllInBatch(removedMids.mapNotNull { existing[it] })
		val existingGroups = groups.findAll().associateBy { it.tagId }
		groups.deleteAllInBatch(existingGroups.filterKeys { it !in tagIds }.values)

		groups.saveAll(tags.map { toGroup(it, existingGroups[it.tagid]) })
		followers.saveAll(followings.map { toFollower(it, existing[it.mid], now) })
		followerGroups.saveAll(
			followings.flatMap { f -> f.tag.orEmpty().distinct().filter { it in tagIds }.map { FollowerGroup(f.mid, it) } },
		)
		settings.save(Setting(LAST_SYNCED_AT, now.toString()))
		return SyncResultResponse(followings.size, tags.size, removedMids.size, !complete)
	}

	private fun toGroup(tag: BiliTag, current: FollowGroup?): FollowGroup {
		val target = current ?: FollowGroup(tag.tagid, tag.name, tag.count, false)
		target.name = tag.name
		target.count = tag.count
		target.isSpecial = tag.tagid == DEFAULT_TAG_ID || tag.tagid == SPECIAL_TAG_ID
		return target
	}

	private fun toFollower(f: BiliFollowing, current: Follower?, now: Instant): Follower {
		val target = current ?: Follower(
			mid = f.mid, uname = "", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
			isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
			uploadsCheckedAt = null, syncedAt = now, quietSince = null,
		)
		target.uname = f.uname
		target.face = f.face
		target.sign = f.sign.orEmpty()
		target.officialDesc = f.officialVerify?.desc?.takeIf { it.isNotEmpty() }
		target.officialType = f.officialVerify?.type ?: -1
		target.vipStatus = f.vip?.vipStatus ?: 0
		target.isMutual = f.attribute == MUTUAL_ATTRIBUTE
		target.followedAt = if (f.mtime > 0) Instant.ofEpochSecond(f.mtime) else null
		target.isDeactivated = f.uname == DEACTIVATED_NAME
		target.syncedAt = now
		return target
	}

	/** When a snapshot was last persisted; null before the first sync. Unparseable values count as never. */
	fun lastSyncedAt(): Instant? = settings.findById(LAST_SYNCED_AT)
		.map { runCatching { Instant.parse(it.value) }.getOrNull() }
		.orElse(null)

	private companion object {
		const val LAST_SYNCED_AT = "last_synced_at"
		const val DEFAULT_TAG_ID = 0L
		const val SPECIAL_TAG_ID = -10L
		const val MUTUAL_ATTRIBUTE = 6
		const val DEACTIVATED_NAME = "账号已注销"
	}
}
