package io.github.lookoutldz.bilifollower.entity

import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.IdClass

@Entity
@IdClass(FollowerGroupId::class)
class FollowerGroup(
	@Id
	var mid: Long,
	@Id
	var tagId: Long,
)
