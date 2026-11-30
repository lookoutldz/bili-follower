package io.github.lookoutldz.bilifollower.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import java.time.Instant

@Entity
class Follower(
	@Id
	var mid: Long,
	var uname: String,
	var face: String,
	var sign: String,
	var officialDesc: String?,
	var officialType: Int,
	var vipStatus: Int,
	@Column(name = "is_mutual")
	var isMutual: Boolean,
	var followedAt: Instant?,
	@Column(name = "is_deactivated")
	var isDeactivated: Boolean,
	var lastUploadAt: Instant?,
	var uploadsCheckedAt: Instant?,
	var syncedAt: Instant,
	var quietSince: Instant?,
)
