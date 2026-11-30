package io.github.lookoutldz.bilifollower.entity

import io.github.lookoutldz.bilifollower.enumeration.VideoSource
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import java.time.Instant

@Entity
class Video(
	@Id
	var bvid: String,
	var mid: Long,
	var title: String,
	var cover: String,
	var pubAt: Instant,
	var duration: Int,
	@Enumerated(EnumType.STRING)
	var source: VideoSource,
)
