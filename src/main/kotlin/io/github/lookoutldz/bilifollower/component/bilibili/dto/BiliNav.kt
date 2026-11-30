package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliNav(
	@param:JsonProperty("isLogin") val isLogin: Boolean = false,
	val mid: Long = 0,
	val uname: String = "",
	val face: String = "",
	@param:JsonProperty("wbi_img") val wbiImg: BiliWbiImg? = null,
)
