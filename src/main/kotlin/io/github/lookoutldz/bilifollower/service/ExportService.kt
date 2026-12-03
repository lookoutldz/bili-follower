package io.github.lookoutldz.bilifollower.service

import io.github.lookoutldz.bilifollower.dto.ExportFile
import io.github.lookoutldz.bilifollower.dto.ExportItem
import io.github.lookoutldz.bilifollower.repository.FollowGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerGroupRepository
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.repository.VideoRepository
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Builds the export file from local data. Only reads; never calls Bilibili. */
@Service
class ExportService(
	private val followers: FollowerRepository,
	private val groups: FollowGroupRepository,
	private val followerGroups: FollowerGroupRepository,
	private val videos: VideoRepository,
	private val clock: Clock,
) {

	fun export(): ExportFile {
		// Everything is read up front: the data set is one person's followings.
		val all = followers.findAll().sortedBy { it.mid }
		val names = groups.findAll().filter { it.tagId != GroupRules.DEFAULT_TAG_ID }.associate { it.tagId to it.name }
		val tagsByMid = followerGroups.findAll().groupBy({ it.mid }, { it.tagId })
		val videosByMid = videos.findAll().groupBy { it.mid }
		val items = all.map { f ->
			ExportItem(
				mid = f.mid,
				uname = f.uname,
				sign = f.sign,
				groups = tagsByMid[f.mid].orEmpty().sorted().mapNotNull { names[it] },
				followedAt = f.followedAt,
				recentTitles = videosByMid[f.mid].orEmpty().sortedByDescending { it.pubAt }.take(RECENT_TITLES).map { it.title },
			)
		}
		return ExportFile(exportedAt = clock.instant(), followings = items)
	}

	/** The suggested file name. The user's local time, not UTC: the name tells them when they exported. */
	fun fileName(file: ExportFile): String =
		"bili-follower-${FILE_TIME.format(file.exportedAt.atZone(ZoneId.systemDefault()))}.json"

	private companion object {
		val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")
		const val RECENT_TITLES = 3
	}
}
