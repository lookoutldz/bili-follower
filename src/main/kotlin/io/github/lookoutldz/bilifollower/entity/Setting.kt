package io.github.lookoutldz.bilifollower.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id

@Entity
class Setting(
	@Id
	@Column(name = "setting_key")
	var key: String,
	@Column(name = "setting_value")
	var value: String,
)
