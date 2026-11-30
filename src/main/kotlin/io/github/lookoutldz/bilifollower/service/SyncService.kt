package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.component.bilibili.BilibiliRelationApi
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliFollowing
import io.github.lookoutldz.bilifollower.dto.SyncResultResponse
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
		var page = 1
		while (true) {
			val batch = api.followings(vmid, page, PAGE_SIZE)
			followings += batch
			if (batch.size < PAGE_SIZE) break
			page++
		}
		return persister.persist(tags, followings.distinctBy { it.mid })
	}

	private companion object {
		const val ACCOUNT_ID = 1
		const val PAGE_SIZE = 50
	}
}
