package io.github.lookoutldz.bilifollower.dto

import io.github.lookoutldz.bilifollower.enumeration.FollowerScope
import io.github.lookoutldz.bilifollower.enumeration.FollowerSort

/** Filter, sort and paging of the following list. [page] starts at 1 and [size] is at most 200. */
data class FollowerQuery(
	val scope: FollowerScope = FollowerScope.ALL,
	val tagId: Long? = null,
	val q: String? = null,
	val mutual: Boolean? = null,
	val verified: Boolean? = null,
	val inactiveMonths: Int? = null,
	val sort: FollowerSort = FollowerSort.FOLLOWED_DESC,
	val page: Int = 1,
	val size: Int = 100,
)
