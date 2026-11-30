package io.github.lookoutldz.bilifollower.dto

import java.time.Instant

data class ExportItem(
	val mid: Long,
	val uname: String,
	val sign: String,
	val groups: List<String>,
	val followedAt: Instant?,
	val recentTitles: List<String>,
)
