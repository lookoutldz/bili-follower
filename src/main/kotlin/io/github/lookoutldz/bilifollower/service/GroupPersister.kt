package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.entity.FollowGroup
import io.github.lookoutldz.bilifollower.entity.FollowerGroup
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/** Short local transactions for group changes. Performs no network calls. */
@Component
class GroupPersister(
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
) {

	@Transactional
	fun createGroup(tagId: Long, name: String) {
		groups.save(FollowGroup(tagId, name, 0, false))
	}

	@Transactional
	fun renameGroup(tagId: Long, name: String) {
		groups.findById(tagId).ifPresent { it.name = name }
	}

	@Transactional
	fun deleteGroup(tagId: Long) {
		followerGroups.deleteByTagId(tagId)
		groups.deleteById(tagId)
	}

	/** Replaces the group memberships of each mid in [memberships] with the given tag ids. */
	@Transactional
	fun replaceMemberships(memberships: Map<Long, Set<Long>>) {
		val existing = followerGroups.findByMidIn(memberships.keys)
		val wanted = memberships.flatMap { (mid, tagIds) -> tagIds.map { FollowerGroup(mid, it) } }
		val wantedKeys = wanted.map { it.mid to it.tagId }.toSet()
		val existingKeys = existing.map { it.mid to it.tagId }.toSet()
		followerGroups.deleteAll(existing.filter { (it.mid to it.tagId) !in wantedKeys })
		followerGroups.saveAll(wanted.filter { (it.mid to it.tagId) !in existingKeys })
	}
}
