package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.entity.Follower
import io.github.lookoutldz.bilifollower.repository.FollowerRepository
import io.github.lookoutldz.bilifollower.component.ui.UiManager
import io.github.lookoutldz.bilifollower.dto.ExportFile
import io.github.lookoutldz.bilifollower.exception.BadRequestException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockMultipartFile
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import java.time.Instant

@SpringBootTest
@AutoConfigureMockMvc
class ImportExportControllerTest @Autowired constructor(
	private val mvc: MockMvc,
	private val followers: FollowerRepository,
	private val objectMapper: ObjectMapper,
) {

	@MockitoBean
	private lateinit var ui: UiManager


	@BeforeEach
	fun reset() {
		followers.deleteAll()
		followers.save(
			Follower(
				mid = 2, uname = "乙", face = "", sign = "", officialDesc = null, officialType = -1, vipStatus = 0,
				isMutual = false, followedAt = null, isDeactivated = false, lastUploadAt = null,
				uploadsCheckedAt = null, syncedAt = Instant.EPOCH, quietSince = null,
			),
		)
	}

	private fun upload(bytes: ByteArray, header: Boolean = true) =
		multipart("/api/import/preview").file(MockMultipartFile("file", "f.json", "application/json", bytes))
			.header(HttpHeaders.HOST, "localhost").also { if (header) it.header("X-Bili-Follower", "1") }

	@Test
	fun `export returns the file with an attachment header`() {
		mvc.perform(get("/api/export").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(content().contentTypeCompatibleWith("application/json"))
			.andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, org.hamcrest.Matchers.matchesPattern("""attachment; filename="bili-follower-\d{8}-\d{4}\.json"""")))
			.andExpect(jsonPath("$.format").value("bili-follower/v1"))
			.andExpect(jsonPath("$.exportedAt").isString)
			.andExpect(jsonPath("$.followings[0].mid").value(2))
			.andExpect(jsonPath("$.followings[0].uname").value("乙"))
			.andExpect(jsonPath("$.followings[0].groups").isArray)
			.andExpect(jsonPath("$.followings[0].recentTitles").isArray)
	}

	@Test
	fun `preview parses an upload and writes nothing`() {
		mvc.perform(upload("""[{"用户名":"甲","UID":1},{"用户名":"乙","UID":2}]""".toByteArray()))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.total").value(2))
			.andExpect(jsonPath("$.alreadyFollowing").value(1))
			.andExpect(jsonPath("$.items[0].mid").value(1))
			.andExpect(jsonPath("$.items[0].alreadyFollowing").value(false))
			.andExpect(jsonPath("$.items[1].alreadyFollowing").value(true))
		org.junit.jupiter.api.Assertions.assertEquals(1, followers.count())
	}

	@Test
	fun `preview of an unknown format is a 400`() {
		mvc.perform(upload("""{"x":1}""".toByteArray()))
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.message").value("无法识别的文件格式"))
	}

	@Test
	fun `both endpoints require the client header`() {
		mvc.perform(upload("[]".toByteArray(), header = false)).andExpect(status().isForbidden)
		mvc.perform(get("/api/export").header(HttpHeaders.HOST, "localhost")).andExpect(status().isForbidden)
	}

	private fun save() = post("/api/export:save").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1")

	@Test
	fun `save writes the export to the chosen file`(@TempDir tempDir: Path) {
		val target = tempDir.resolve("out.json")
		`when`(ui.chooseSaveFile(anyString())).thenReturn(target)

		mvc.perform(save())
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.path").value(target.toString()))

		val written = objectMapper.readValue(target.readText(), ExportFile::class.java)
		assertEquals("bili-follower/v1", written.format)
		assertEquals(listOf(2L), written.followings.map { it.mid })
	}

	@Test
	fun `save suggests the timestamped name`(@TempDir tempDir: Path) {
		var suggested: String? = null
		`when`(ui.chooseSaveFile(anyString())).thenAnswer {
			suggested = it.getArgument(0)
			tempDir.resolve("out.json")
		}

		mvc.perform(save()).andExpect(status().isOk)

		assertTrue(Regex("""bili-follower-\d{8}-\d{4}\.json""").matches(suggested.orEmpty()), suggested)
	}

	@Test
	fun `save cancelled returns no content`(@TempDir tempDir: Path) {
		`when`(ui.chooseSaveFile(anyString())).thenReturn(null)

		mvc.perform(save()).andExpect(status().isNoContent)

		assertTrue(tempDir.listDirectoryEntries().isEmpty())
	}

	@Test
	fun `save outside the window is rejected`() {
		`when`(ui.chooseSaveFile(anyString())).thenThrow(BadRequestException("只有应用窗口支持另存为"))

		mvc.perform(save())
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.message").value("只有应用窗口支持另存为"))
	}

	@Test
	fun `save into an unwritable location is a 400`(@TempDir tempDir: Path) {
		val target = tempDir.resolve("missing-dir").resolve("out.json")
		`when`(ui.chooseSaveFile(anyString())).thenReturn(target)

		mvc.perform(save())
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.message").value("无法写入 $target"))
		assertTrue(!target.exists())
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
		}
	}
}
