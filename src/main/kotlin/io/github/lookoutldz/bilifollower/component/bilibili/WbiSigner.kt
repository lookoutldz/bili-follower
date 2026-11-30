package io.github.lookoutldz.bilifollower.component.bilibili

import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** WBI request signing, see bilibili-API-collect `docs/misc/sign/wbi.md`. */
object WbiSigner {

	private val MIXIN_TABLE = intArrayOf(
		46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35, 27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39,
		12, 38, 41, 13, 37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4, 22, 25, 54, 21, 56, 59, 6, 63,
		57, 62, 11, 36, 20, 34, 44, 52,
	)

	private val FORBIDDEN = setOf('!', '\'', '(', ')', '*')

	fun mixinKey(imgKey: String, subKey: String): String {
		val raw = imgKey + subKey
		return MIXIN_TABLE.take(32).map { raw[it] }.joinToString("")
	}

	/** Returns the filtered params plus `wts` and `w_rid`, in key order. Null values are dropped. */
	fun sign(params: Map<String, Any?>, mixinKey: String, wts: Long): Map<String, String> {
		val all = sortedMapOf<String, String>()
		for ((k, v) in params) {
			if (v != null) all[k] = v.toString().filterNot { it in FORBIDDEN }
		}
		all["wts"] = wts.toString()
		val query = all.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value)}" }
		all["w_rid"] = md5Hex(query + mixinKey)
		return all
	}

	/** Percent-encoding as JS `encodeURIComponent` does it (space as %20). */
	fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)
		.replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

	private fun md5Hex(text: String): String =
		MessageDigest.getInstance("MD5").digest(text.toByteArray(StandardCharsets.UTF_8))
			.joinToString("") { "%02x".format(it) }
}
