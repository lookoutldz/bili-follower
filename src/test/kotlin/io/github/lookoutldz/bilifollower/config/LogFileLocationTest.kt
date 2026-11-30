package io.github.lookoutldz.bilifollower.config

import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.core.FileAppender
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.core.env.Environment
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 日志文件写在数据目录下的 logs/ 中；测试的数据目录是临时目录，因此测试日志不会落到 ~/.bili-follower。 */
@SpringBootTest
class LogFileLocationTest {

	@Autowired
	lateinit var properties: AppProperties

	@Autowired
	lateinit var environment: Environment

	@Test
	fun `日志文件解析到数据目录下的logs目录`() {
		val expected = properties.dataDir.resolve("logs").resolve("bili-follower.log").toAbsolutePath().normalize()
		val configured = assertNotNull(environment.getProperty("logging.file.name"))
		assertEquals(expected, Path.of(configured).toAbsolutePath().normalize())
	}

	@Test
	fun `logback文件追加器写在临时目录中且不是真实目录`() {
		val context = LoggerFactory.getILoggerFactory() as LoggerContext
		val file = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).iteratorForAppenders().asSequence()
			.filterIsInstance<FileAppender<*>>().map { Path.of(it.file).toAbsolutePath().normalize() }.single()
		val tmp = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize()
		val real = Path.of(System.getProperty("user.home"), ".bili-follower").toAbsolutePath().normalize()
		assertTrue(file.endsWith(Path.of("logs", "bili-follower.log")), "$file")
		assertTrue(file.startsWith(tmp) || file.parent.toRealPath().startsWith(tmp.toRealPath()), "$file 不在 $tmp 下")
		assertTrue(!file.startsWith(real), "$file 在真实目录下")
	}
}
