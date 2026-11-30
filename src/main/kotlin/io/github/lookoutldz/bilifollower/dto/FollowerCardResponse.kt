package io.github.lookoutldz.bilifollower.dto

import java.time.Instant

data class FollowerCardResponse(
	val mid: Long,
	val uname: String,
	val face: String,
	val sign: String,
	val officialDesc: String?,
	val isMutual: Boolean,
	val isDeactivated: Boolean,
	val isSpecial: Boolean,
	val isPending: Boolean,
	val followedAt: Instant?,
	val lastUploadAt: Instant?,
	val quietSince: Instant?,
	val tagIds: List<Long>,
	val recentVideos: List<VideoBrief>,
)
