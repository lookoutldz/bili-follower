package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonProperty

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliFeedModules(
	@param:JsonProperty("module_author") val author: BiliFeedAuthor? = null,
	@param:JsonProperty("module_dynamic") val dynamic: BiliFeedDynamic? = null,
)
