package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.FeedVideo
import io.github.lookoutldz.bilifollower.entity.Video
import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/** Short local transactions for fetched videos. Performs no network calls. */
@Component
class VideoPersister(
	private val videos: VideoRepository,
	private val followers: FollowerRepository,
) {

	/**
	 * Upserts [incoming] by bvid (an existing video keeps its source), keeps only the newest [KEEP_PER_MID] videos per
	 * mid across all sources, and moves `lastUploadAt` forward. Mids that are not local followers are ignored.
	 */
	@Transactional
	fun saveVideos(incoming: List<FeedVideo>, source: VideoSource) {
		val byMid = incoming.distinctBy { it.bvid }.groupBy { it.mid }
		if (byMid.isEmpty()) return
		val followersByMid = followers.findAllById(byMid.keys).associateBy { it.mid }
		val existingByMid = videos.findByMidIn(followersByMid.keys).groupBy { it.mid }
		for ((mid, fresh) in byMid) {
			val follower = followersByMid[mid] ?: continue
			val current = existingByMid[mid].orEmpty().associateByTo(LinkedHashMap()) { it.bvid }
			for (v in fresh) {
				val row = current[v.bvid]
				if (row == null) {
					current[v.bvid] = videos.save(Video(v.bvid, mid, v.title, v.cover, v.pubAt, v.durationSeconds, source))
				} else {
					row.title = v.title
					row.cover = v.cover
					row.pubAt = v.pubAt
					row.duration = v.durationSeconds
				}
			}
			val excess = current.values.sortedByDescending { it.pubAt }.drop(KEEP_PER_MID)
			if (excess.isNotEmpty()) videos.deleteAll(excess)
			val newest = fresh.maxOf { it.pubAt }
			val last = follower.lastUploadAt
			if (last == null || newest.isAfter(last)) follower.lastUploadAt = newest
		}
	}

	/**
	 * Saves the result of checking one person's uploads (source UPLOADS) and records the check. With no videos the
	 * person is confirmed quiet since `followedAt` (or the epoch when unknown); never later than an earlier value.
	 * A mid that is not a local follower is ignored.
	 */
	@Transactional
	fun saveUploads(mid: Long, uploads: List<FeedVideo>, checkedAt: Instant) {
		val follower = followers.findById(mid).orElse(null) ?: return
		saveVideos(uploads, VideoSource.UPLOADS)
		follower.uploadsCheckedAt = checkedAt
		if (uploads.isEmpty()) {
			val quiet = follower.followedAt ?: Instant.EPOCH
			val old = follower.quietSince
			if (old == null || old.isAfter(quiet)) follower.quietSince = quiet
		}
	}

	/**
	 * After a feed walk that covered everything from [since] to now: followers not in [seenMids] (mids with a video at
	 * or after [since]) and without a known upload at or after [since] get `quietSince = min(old, since)`.
	 */
	@Transactional
	fun markQuietSince(since: Instant, seenMids: Set<Long>) {
		for (f in followers.findAll()) {
			if (f.mid in seenMids) continue
			val last = f.lastUploadAt
			if (last != null && !last.isBefore(since)) continue
			val quiet = f.quietSince
			if (quiet == null || quiet.isAfter(since)) f.quietSince = since
		}
	}

	private companion object {
		const val KEEP_PER_MID = 5
	}
}
