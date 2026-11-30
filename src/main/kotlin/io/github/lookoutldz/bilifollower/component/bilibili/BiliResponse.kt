package io.github.lookoutldz.bilifollower.component.bilibili

data class BiliResponse<T>(val code: Int, val message: String = "", val data: T? = null)
