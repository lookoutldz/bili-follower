package io.github.lookoutldz.bilifollower.repository

import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.entity.FollowerGroupId
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.transaction.annotation.Transactional

interface FollowerGroupRepository : JpaRepository<FollowerGroup, FollowerGroupId> {

	fun findByMidIn(mids: Collection<Long>): List<FollowerGroup>

	@Transactional
	fun deleteByMid(mid: Long)

	@Transactional
	fun deleteByTagId(tagId: Long)
}
