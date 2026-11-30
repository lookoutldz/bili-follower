package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliFeedArchive(
	val bvid: String? = null,
	val title: String = "",
	val cover: String = "",
	@param:JsonProperty("duration_text") val durationText: String? = null,
)
