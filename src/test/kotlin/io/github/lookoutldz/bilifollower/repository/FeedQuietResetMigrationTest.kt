package io.github.lookoutldz.bilifollower.repository

import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SingleConnectionDataSource
import java.nio.file.Files
import kotlin.test.assertEquals

/** V3 清空 SYNC_FEED 旧逻辑写下的 quiet_since，其他列不受影响。 */
class FeedQuietResetMigrationTest {

	@Test
	fun `V3把所有quiet_since清空`() {
		val db = Files.createTempDirectory("bili-follower-v3-test").resolve("v3.db")
		val ds = SingleConnectionDataSource("jdbc:sqlite:$db", true)
		try {
			fun flyway(target: String) = Flyway.configure().dataSource(ds).locations("classpath:db/migration").target(target).load()
			flyway("2").migrate()
			val jdbc = JdbcTemplate(ds)
			for ((mid, quiet) in listOf(1L to 1760000000000L, 2L to null)) {
				jdbc.update(
					"""INSERT INTO follower (mid, uname, face, sign, official_type, vip_status, is_mutual, is_deactivated,
					   last_upload_at, synced_at, quiet_since) VALUES (?, 'u', '', '', -1, 0, 0, 0, 1700000000000, 0, ?)""",
					mid, quiet,
				)
			}

			flyway("3").migrate()

			assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM follower WHERE quiet_since IS NOT NULL", Int::class.java))
			assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM follower WHERE last_upload_at = 1700000000000", Int::class.java))
		} finally {
			ds.destroy()
		}
	}
}
