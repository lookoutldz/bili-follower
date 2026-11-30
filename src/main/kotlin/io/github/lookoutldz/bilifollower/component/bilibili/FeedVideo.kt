package io.github.lookoutldz.bilifollower.component.bilibili

import java.time.Instant

data class FeedVideo(
	val mid: Long,
	val bvid: String,
	val title: String,
	val cover: String,
	val pubAt: Instant,
	val durationSeconds: Int,
)
