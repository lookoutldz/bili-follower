package io.github.lookoutldz.bilifollower.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id

@Entity
class FollowGroup(
	@Id
	var tagId: Long,
	var name: String,
	var count: Int,
	@Column(name = "is_special")
	var isSpecial: Boolean,
)
