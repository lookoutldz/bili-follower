package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/** Inner `code`: 0 confirmed, 86101 waiting, 86090 scanned, 86038 expired. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliQrPoll(val code: Int, val message: String = "")
