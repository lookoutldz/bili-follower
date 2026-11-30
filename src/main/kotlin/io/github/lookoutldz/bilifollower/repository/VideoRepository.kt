package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.Video
import org.springframework.data.jpa.repository.JpaRepository

interface VideoRepository : JpaRepository<Video, String> {

	fun findTop3ByMidOrderByPubAtDesc(mid: Long): List<Video>

	fun findByMidIn(mids: Collection<Long>): List<Video>
}
