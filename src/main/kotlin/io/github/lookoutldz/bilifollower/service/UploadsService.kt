package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliSpaceApi
import io.github.lookoutldz.bilifollower.dto.FollowerCardResponse
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration

/** Checks a person's recent uploads: network first, then one short transaction in [VideoPersister]. */
@Service
class UploadsService(
	private val space: BilibiliSpaceApi,
	private val persister: VideoPersister,
	private val followers: FollowerRepository,
	private val query: FollowerQueryService,
	private val clock: Clock,
) {

	/** Fetches and saves the latest uploads of [mid] (source UPLOADS) and returns the updated card. */
	fun refresh(mid: Long): FollowerCardResponse {
		check(mid)
		return query.get(mid)
	}

	/** Same as [refresh] without building a card; used by the FETCH_UPLOADS job. Unknown mid is a 400. */
	fun check(mid: Long) {
		if (!followers.existsById(mid)) throw BadRequestException("未知的关注对象")
		val uploads = space.recentUploads(mid)
		persister.saveUploads(mid, uploads, clock.instant())
	}

	/**
	 * FETCH_UPLOADS default targets: no known last upload and not checked in the last 30 days. A `quietSince` alone
	 * does not exclude anyone: a feed sync may have inferred it from Bilibili's short feed history.
	 */
	fun defaultTargets(): List<Long> {
		val staleBefore = clock.instant().minus(RECHECK_AFTER)
		return followers.findAll()
			.filter { it.lastUploadAt == null }
			.filter { f -> f.uploadsCheckedAt.let { it == null || it.isBefore(staleBefore) } }
			.map { it.mid }
	}

	private companion object {
		val RECHECK_AFTER: Duration = Duration.ofDays(30)
	}
}
