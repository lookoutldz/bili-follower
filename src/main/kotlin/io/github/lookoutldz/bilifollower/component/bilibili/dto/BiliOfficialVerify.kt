package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliOfficialVerify(val type: Int = -1, val desc: String? = null)
