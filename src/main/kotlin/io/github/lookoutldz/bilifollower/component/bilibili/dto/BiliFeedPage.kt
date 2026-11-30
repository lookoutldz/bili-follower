package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

/** `data` of `/x/polymer/web-dynamic/v1/feed/all`. Only the fields the app reads are mapped; [hasMore] is null when missing. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliFeedPage(
	@param:JsonProperty("has_more") val hasMore: Boolean? = null,
	val offset: String? = null,
	val items: List<BiliFeedItem> = emptyList(),
)
