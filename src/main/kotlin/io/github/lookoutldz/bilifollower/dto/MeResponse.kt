package io.github.lookoutldz.bilifollower.dto

/** Public account profile. Never carries cookies. */
data class MeResponse(val mid: Long, val uname: String, val face: String)
