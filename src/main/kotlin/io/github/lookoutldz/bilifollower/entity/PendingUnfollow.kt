package io.github.lookoutldz.bilifollower.entity

import jakarta.persistence.Entity
import jakarta.persistence.Id
import java.time.Instant

@Entity
class PendingUnfollow(
	@Id
	var mid: Long,
	var addedAt: Instant,
	var note: String?,
)
