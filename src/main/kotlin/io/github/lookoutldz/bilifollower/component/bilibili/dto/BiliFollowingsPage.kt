package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliFollowingsPage(val list: List<BiliFollowing> = emptyList(), val total: Int = 0)
