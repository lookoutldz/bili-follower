package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.dto.ExportFile
import io.github.lookoutldz.bilifollower.dto.ImportPreviewItem
import io.github.lookoutldz.bilifollower.dto.ImportPreviewResponse
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import org.springframework.stereotype.Service
import tools.jackson.core.JacksonException
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper

/**
 * Parses an uploaded file and compares it with the local followings. Two shapes are accepted: this project's
 * [ExportFile] (an object whose `format` starts with `bili-follower/`) and the old Python tool's array of objects
 * with `UID` and `用户名`. Preview never writes anything.
 */
@Service
class ImportService(
	private val followers: FollowerRepository,
	private val mapper: ObjectMapper,
) {

	private data class Entry(val mid: Long, val uname: String)

	fun preview(content: ByteArray): ImportPreviewResponse {
		val entries = parse(content)
		// Chunked: SQLite limits the number of bind variables per statement.
		val followed = entries.map { it.mid }.chunked(LOOKUP_BATCH)
			.flatMapTo(HashSet()) { batch -> followers.findAllById(batch).map { it.mid } }
		val items = entries.map { ImportPreviewItem(it.mid, it.uname, it.mid in followed) }
		return ImportPreviewResponse(items, items.size, items.count { it.alreadyFollowing })
	}

	/** Entries in file order, one per distinct mid (the first occurrence wins). */
	private fun parse(content: ByteArray): List<Entry> {
		val root = try {
			mapper.readTree(content)
		} catch (e: JacksonException) {
			throw unrecognized()
		}
		val entries = when {
			root.isObject && root.get("format")?.takeIf { it.isString }?.stringValue()?.startsWith(ExportFile.FORMAT_PREFIX) == true ->
				elements(root.get("followings"), "mid", "uname")
			root.isArray && root.all { it.isObject && it.has("UID") } -> elements(root, "UID", "用户名")
			else -> throw unrecognized()
		}
		val distinct = entries.distinctBy { it.mid }
		if (distinct.size > MAX_ENTRIES) throw BadRequestException("导入的人数过多（最多 $MAX_ENTRIES 人）")
		return distinct
	}

	private fun elements(array: JsonNode?, midField: String, nameField: String): List<Entry> {
		if (array == null || !array.isArray) throw unrecognized()
		val entries = ArrayList<Entry>()
		for (node in array) {
			if (!node.isObject) throw unrecognized()
			entries += Entry(uid(node.get(midField)), node.get(nameField)?.takeIf { it.isString }?.stringValue().orEmpty())
		}
		return entries
	}

	/** A positive integer, as a JSON number or a numeric string. */
	private fun uid(node: JsonNode?): Long {
		val value = when {
			node == null -> null
			node.isIntegralNumber && node.canConvertToLong() -> node.longValue()
			node.isString -> node.stringValue().trim().toLongOrNull()
			else -> null
		}
		if (value == null || value <= 0) throw BadRequestException("文件中包含无效的 UID")
		return value
	}

	private companion object {
		const val MAX_ENTRIES = 10_000
		const val LOOKUP_BATCH = 500
	}

	private fun unrecognized() = BadRequestException("无法识别的文件格式")
}
