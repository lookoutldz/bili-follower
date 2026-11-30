package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.entity.FollowerGroup

/** Shared definitions of the special groups and of "ungrouped". */
object GroupRules {
	const val DEFAULT_TAG_ID = 0L
	const val SPECIAL_FOLLOW_ID = -10L
	val SPECIAL_IDS = setOf(DEFAULT_TAG_ID, SPECIAL_FOLLOW_ID)

	/** Mids that belong to at least one non-special group; everyone else is ungrouped. */
	fun midsInCustomGroups(relations: Collection<FollowerGroup>): Set<Long> =
		relations.filter { it.tagId !in SPECIAL_IDS }.mapTo(HashSet()) { it.mid }
}
