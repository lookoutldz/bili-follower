package io.github.lookoutldz.bilifollower.component.bilibili

import java.time.Instant

/** One page of the followings feed. [oldestPubAt] covers every item of the page, videos or not; null when none has a time. */
data class FeedPage(
	val videos: List<FeedVideo>,
	val offset: String?,
	val hasMore: Boolean,
	val oldestPubAt: Instant?,
)
