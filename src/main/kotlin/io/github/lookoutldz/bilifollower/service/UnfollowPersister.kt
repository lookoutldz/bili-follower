package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** Removes everything stored locally about one person who is no longer followed, in one short transaction. */
@Component
class UnfollowPersister(
	private val followers: FollowerRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
	private val pending: PendingUnfollowRepository,
) {

	/** Dependents first; foreign-key enforcement must not be relied upon. Safe to call for an unknown mid. */
	@Transactional
	fun remove(mid: Long) {
		followerGroups.deleteByMid(mid)
		videos.deleteByMid(mid)
		pending.deleteById(mid)
		followers.deleteById(mid)
	}
}
