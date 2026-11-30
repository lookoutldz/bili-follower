package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliRelationApi
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliFollowing
import io.github.lookoutldz.bilifollower.dto.SyncResultResponse
import io.github.lookoutldz.bilifollower.dto.SyncStatusResponse
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.repository.AccountRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import org.springframework.stereotype.Service

/** Pulls groups and followings from Bilibili, then hands the snapshot to [SyncPersister]. */
@Service
class SyncService(
	private val api: BilibiliRelationApi,
	private val accounts: AccountRepository,
	private val followers: FollowerRepository,
	private val persister: SyncPersister,
) {

	fun syncFollowings(): SyncResultResponse {
		val vmid = accounts.findById(ACCOUNT_ID).map { it.mid }.orElseThrow { NotLoggedInException() }
		if (vmid <= 0) throw NotLoggedInException()
		// All network calls first; the database is only touched afterwards, in one transaction.
		val tags = api.tags()
		val followings = ArrayList<BiliFollowing>()
		val first = api.followingsPage(vmid, 1, PAGE_SIZE)
		val total = first.total
		followings += first.list
		// Bounded even if Bilibili keeps returning full pages: one page beyond what `total` needs.
		val maxPages = (total + PAGE_SIZE - 1) / PAGE_SIZE + 1
		var lastPageFull = first.list.size >= PAGE_SIZE
		var page = 1
		while (lastPageFull && page < maxPages) {
			page++
			val batch = api.followingsPage(vmid, page, PAGE_SIZE)
			followings += batch.list
			lastPageFull = batch.list.size >= PAGE_SIZE
		}
		val fetched = followings.distinctBy { it.mid }
		// Incomplete when: fewer than reported, paging hit the bound, or an empty result would wipe local data.
		val suspiciousEmpty = fetched.isEmpty() && followers.count() > 0
		val complete = fetched.size >= total && !lastPageFull && !suspiciousEmpty
		return persister.persist(tags, fetched, complete)
	}

	fun status(): SyncStatusResponse = SyncStatusResponse(persister.lastSyncedAt())

	private companion object {
		const val ACCOUNT_ID = 1
		const val PAGE_SIZE = 50
	}
}
