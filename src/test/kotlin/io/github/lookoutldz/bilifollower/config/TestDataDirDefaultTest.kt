package io.github.lookoutldz.bilifollower.config

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** 不覆盖 data-dir 的 Spring 测试必须落在临时目录，而不是 ~/.bili-follower。 */
@SpringBootTest
class TestDataDirDefaultTest {

	@Autowired
	lateinit var properties: AppProperties

	@Test
	fun `未覆盖data-dir时解析到临时目录且不是真实目录`() {
		val dir = properties.dataDir.toAbsolutePath().normalize()
		val tmp = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize()
		val real = Path.of(System.getProperty("user.home"), ".bili-follower").toAbsolutePath().normalize()
		assertNotEquals(real, dir)
		assertTrue(dir.startsWith(tmp) || dir.toRealPath().startsWith(tmp.toRealPath()), "$dir 不在 $tmp 下")
		assertTrue(dir.fileName.toString().startsWith("bili-follower-test-"))
		assertEquals(36, dir.fileName.toString().removePrefix("bili-follower-test-").length, "random.uuid 未被解析")
	}
}
