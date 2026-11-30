package io.github.lookoutldz.bilifollower.component.bilibili.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class BiliFeedItem(val modules: BiliFeedModules? = null)
