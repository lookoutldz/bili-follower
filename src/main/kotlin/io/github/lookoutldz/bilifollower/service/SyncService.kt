package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliRelationApi
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliFollowing
import io.github.lookoutldz.bilifollower.dto.SyncResultResponse
import io.github.lookoutldz.bilifollower.dto.SyncStatusResponse
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.repository.AccountRepository
import org.springframework.stereotype.Service

/** Pulls groups and followings from Bilibili, then hands the snapshot to [SyncPersister]. */
@Service
class SyncService(
	private val api: BilibiliRelationApi,
	private val accounts: AccountRepository,
	private val persister: SyncPersister,
) {

	fun syncFollowings(): SyncResultResponse {
		val vmid = accounts.findById(ACCOUNT_ID).map { it.mid }.orElseThrow { NotLoggedInException() }
		if (vmid <= 0) throw NotLoggedInException()
		// All network calls first; the database is only touched afterwards, in one transaction.
		val tags = api.tags()
		val followings = ArrayList<BiliFollowing>()
		var total = 0
		var page = 1
		while (true) {
			val batch = api.followingsPage(vmid, page, PAGE_SIZE)
			if (page == 1) total = batch.total
			followings += batch.list
			if (batch.list.size < PAGE_SIZE) break
			page++
		}
		val fetched = followings.distinctBy { it.mid }
		return persister.persist(tags, fetched, complete = fetched.size >= total)
	}

	fun status(): SyncStatusResponse = SyncStatusResponse(persister.lastSyncedAt())

	private companion object {
		const val ACCOUNT_ID = 1
		const val PAGE_SIZE = 50
	}
}
