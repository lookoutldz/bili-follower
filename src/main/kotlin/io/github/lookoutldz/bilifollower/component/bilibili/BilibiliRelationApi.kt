package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliFollowing
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliFollowingsPage
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliTag
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliTagCreated
import org.springframework.core.ParameterizedTypeReference
import org.springframework.stereotype.Component

/** Following and follow-group endpoints. None of them are exempt from the gate. */
@Component
class BilibiliRelationApi(private val http: BilibiliHttp) {

	fun tags(): List<BiliTag> = http.get(TAGS, emptyMap(), TAGS_TYPE)

	fun followings(vmid: Long, pn: Int, ps: Int = 50): List<BiliFollowing> = followingsPage(vmid, pn, ps).list

	/** One page including the reported `total`. */
	fun followingsPage(vmid: Long, pn: Int, ps: Int = 50): BiliFollowingsPage =
		http.get(
			FOLLOWINGS,
			mapOf("vmid" to vmid, "pn" to pn, "ps" to ps, "order" to "desc"),
			FOLLOWINGS_TYPE,
		)

	fun createTag(name: String): Long = http.postForm(TAG_CREATE, mapOf("tag" to name), TAG_CREATED_TYPE).tagid

	fun renameTag(tagId: Long, name: String) =
		http.postFormAction(TAG_UPDATE, mapOf("tagid" to tagId, "name" to name))

	fun deleteTag(tagId: Long) = http.postFormAction(TAG_DEL, mapOf("tagid" to tagId))

	/** `tags/addUsers`: replaces the groups of [fids] with [tagIds]. */
	fun setUserTags(fids: List<Long>, tagIds: List<Long>) =
		http.postFormAction(TAGS_ADD_USERS, mapOf("fids" to fids.joinToString(","), "tagids" to tagIds.joinToString(",")))

	/** `tags/copyUsers`: adds [fids] to [tagIds] without removing existing groups. */
	fun copyUsers(fids: List<Long>, tagIds: List<Long>) =
		http.postFormAction(TAGS_COPY_USERS, mapOf("fids" to fids.joinToString(","), "tagids" to tagIds.joinToString(",")))

	/**
	 * `modify`: [act] 1 follows and 2 unfollows [fid]. Business errors (such as "not following") surface as
	 * BilibiliApiException.
	 */
	fun modify(fid: Long, act: Int) =
		http.postFormAction(MODIFY, mapOf("fid" to fid, "act" to act, "re_src" to RE_SRC))

	private companion object {
		/** Request source marker sent with follow/unfollow; 11 is the value of the web "following list" page. */
		const val RE_SRC = 11
		const val BASE = "https://api.bilibili.com/x/relation"
		const val TAGS = "$BASE/tags"
		const val FOLLOWINGS = "$BASE/followings"
		const val TAG_CREATE = "$BASE/tag/create"
		const val TAG_UPDATE = "$BASE/tag/update"
		const val TAG_DEL = "$BASE/tag/del"
		const val TAGS_ADD_USERS = "$BASE/tags/addUsers"
		const val TAGS_COPY_USERS = "$BASE/tags/copyUsers"
		const val MODIFY = "$BASE/modify"
		val TAGS_TYPE = object : ParameterizedTypeReference<BiliResponse<List<BiliTag>>>() {}
		val FOLLOWINGS_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliFollowingsPage>>() {}
		val TAG_CREATED_TYPE = object : ParameterizedTypeReference<BiliResponse<BiliTagCreated>>() {}
	}
}
