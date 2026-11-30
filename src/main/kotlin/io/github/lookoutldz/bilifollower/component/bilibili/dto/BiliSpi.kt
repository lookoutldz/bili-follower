package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliSpi(
	@param:JsonProperty("b_3") val b3: String,
	@param:JsonProperty("b_4") val b4: String,
)
