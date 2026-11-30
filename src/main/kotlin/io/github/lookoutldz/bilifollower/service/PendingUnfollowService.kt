package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.dto.FollowerCardResponse
import io.github.lookoutldz.bilifollower.entity.PendingUnfollow
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.PendingUnfollowRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock

/** The list of followings marked for unfollowing. Local only; nothing is sent to Bilibili. */
@Service
class PendingUnfollowService(
	private val pending: PendingUnfollowRepository,
	private val followers: FollowerRepository,
	private val query: FollowerQueryService,
	private val clock: Clock,
) {

	fun list(): List<FollowerCardResponse> {
		val rows = pending.findAll().sortedWith(compareByDescending<PendingUnfollow> { it.addedAt }.thenBy { it.mid })
		if (rows.isEmpty()) return emptyList()
		val byMid = followers.findAllById(rows.map { it.mid }).associateBy { it.mid }
		return query.cards(rows.mapNotNull { byMid[it.mid] }, rows.mapTo(HashSet()) { it.mid }, RECENT_VIDEOS)
	}

	/** Adds the mids that are not listed yet; rows already present keep their addedAt and note. */
	@Transactional
	fun add(mids: List<Long>) {
		val distinct = mids.distinct()
		if (followers.findAllById(distinct).size != distinct.size) throw BadRequestException("Unknown follower in request")
		val existing = pending.findAllById(distinct).mapTo(HashSet()) { it.mid }
		val now = clock.instant()
		pending.saveAll(distinct.filter { it !in existing }.map { PendingUnfollow(it, now, null) })
	}

	@Transactional
	fun remove(mids: List<Long>) {
		pending.deleteAllById(mids.distinct())
	}

	private companion object {
		const val RECENT_VIDEOS = 3
	}
}
