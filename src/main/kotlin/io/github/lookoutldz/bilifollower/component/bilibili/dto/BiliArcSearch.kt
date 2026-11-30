package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/** `data` of `/x/space/wbi/arc/search`. Only the fields the app reads are mapped. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliArcSearch(val list: BiliArcList = BiliArcList())
