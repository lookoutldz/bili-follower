package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.Video
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.transaction.annotation.Transactional

interface VideoRepository : JpaRepository<Video, String> {

	fun findTop3ByMidOrderByPubAtDesc(mid: Long): List<Video>

	fun findByMidIn(mids: Collection<Long>): List<Video>

	@Transactional
	fun deleteByMid(mid: Long)
}
