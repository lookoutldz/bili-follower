package io.github.lookoutldz.bilifollower.component.bilibili

import java.time.Instant

/**
 * One page of the followings feed. [oldestPubAt] covers every item of the page, videos or not; null when none has a
 * time. [hasMore] is null when the response did not say, which is an anomaly.
 */
data class FeedPage(
	val videos: List<FeedVideo>,
	val offset: String?,
	val hasMore: Boolean?,
	val oldestPubAt: Instant?,
	val newestPubAt: Instant? = null,
	val itemCount: Int = videos.size,
)
