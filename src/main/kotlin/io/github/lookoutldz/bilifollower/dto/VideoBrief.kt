package io.github.lookoutldz.bilifollower.dto

import java.time.Instant

data class VideoBrief(val bvid: String, val title: String, val cover: String, val pubAt: Instant)
