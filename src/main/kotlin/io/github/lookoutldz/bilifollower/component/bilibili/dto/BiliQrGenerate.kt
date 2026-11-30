package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliQrGenerate(
	val url: String,
	@param:JsonProperty("qrcode_key") val qrcodeKey: String,
)
