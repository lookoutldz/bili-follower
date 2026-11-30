package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliTag(val tagid: Long, val name: String = "", val count: Int = 0, val tip: String? = null)
