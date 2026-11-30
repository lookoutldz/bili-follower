package io.github.lookoutldz.bilifollower.entity

import jakarta.persistence.Entity
import jakarta.persistence.Id

@Entity
class Account(
	@Id
	var id: Int = 1,
	var mid: Long,
	var uname: String,
	var face: String,
	/** JSON map of cookie name to value. Never log this. */
	var cookies: String,
) {
	override fun toString() = "Account(id=$id, mid=$mid, uname=$uname)"
}
