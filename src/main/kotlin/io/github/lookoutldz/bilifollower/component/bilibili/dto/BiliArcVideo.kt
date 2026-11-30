package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/** One entry of the space upload list: [created] is epoch seconds, [length] is `mm:ss` or `h:mm:ss`. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliArcVideo(
	val bvid: String? = null,
	val title: String = "",
	val pic: String = "",
	val created: Long = 0,
	val length: String? = null,
)
