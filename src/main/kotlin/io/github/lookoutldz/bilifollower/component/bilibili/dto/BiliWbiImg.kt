package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

/** `data.wbi_img` of nav: the file names of the two URLs are the WBI img/sub keys. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliWbiImg(
	@param:JsonProperty("img_url") val imgUrl: String = "",
	@param:JsonProperty("sub_url") val subUrl: String = "",
)
