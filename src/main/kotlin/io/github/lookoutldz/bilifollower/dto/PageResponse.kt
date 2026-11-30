package io.github.lookoutldz.bilifollower.dto

data class PageResponse<T>(val items: List<T>, val page: Int, val size: Int, val total: Long)
