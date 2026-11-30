package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliFollowing(
	val mid: Long,
	val attribute: Int = 0,
	val mtime: Long = 0,
	val tag: List<Long>? = null,
	val uname: String = "",
	val face: String = "",
	val sign: String? = null,
	@param:JsonProperty("official_verify") val officialVerify: BiliOfficialVerify? = null,
	val vip: BiliVip? = null,
)
