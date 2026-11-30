package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.repository.JobRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import tools.jackson.databind.ObjectMapper
import java.nio.file.Files
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
class JobControllerTest @Autowired constructor(
	private val mvc: MockMvc,
	private val jobs: JobRepository,
	private val mapper: ObjectMapper,
) {

	@BeforeEach
	fun clean() {
		jobs.deleteAll()
	}

	private fun send(path: String, body: String? = null): ResultActions {
		val request = post(path).header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1")
		if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body)
		return mvc.perform(request)
	}

	private fun create(): Long {
		send("/api/jobs", """{"type":"FOLLOW_IMPORT","pace":"NIGHT","params":{"mids":[1,2,3]}}""")
			.andExpect(status().isOk)
		return jobs.findAll().single().id ?: error("saved job has an id")
	}

	@Test
	fun createReturnsQueuedJob() {
		send("/api/jobs", """{"type":"FOLLOW_IMPORT","pace":"NIGHT","params":{"mids":[1,2,3]}}""")
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.id").isNumber)
			.andExpect(jsonPath("$.type").value("FOLLOW_IMPORT"))
			.andExpect(jsonPath("$.status").value("QUEUED"))
			.andExpect(jsonPath("$.pace").value("NIGHT"))
			.andExpect(jsonPath("$.total").value(3))
			.andExpect(jsonPath("$.done").value(0))
			.andExpect(jsonPath("$.failed").value(0))
			.andExpect(jsonPath("$.message").value("准备关注 3 人"))
			.andExpect(jsonPath("$.createdAt").isString)
			.andExpect(jsonPath("$.startedAt").value(null as Any?))
			.andExpect(jsonPath("$.finishedAt").value(null as Any?))
			.andExpect(jsonPath("$.cooldownUntil").value(null as Any?))
			.andExpect(jsonPath("$.updatedAt").isString)

		val stored = jobs.findAll().single()
		assertEquals("""{"mids":[1,2,3]}""", stored.params)
		assertEquals(listOf(1L, 2L, 3L), mapper.readTree(stored.cursor).get("mids").values().map { it.longValue() })
	}

	@Test
	fun paceDefaultsToNormal() {
		send("/api/jobs", """{"type":"FOLLOW_IMPORT","params":{"mids":[1]}}""")
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.pace").value("NORMAL"))
			.andExpect(jsonPath("$.total").value(1))
	}

	@Test
	fun createRejectsDuplicatesBadParamsAndUnknownTypes() {
		create()
		send("/api/jobs", """{"type":"FOLLOW_IMPORT","params":{"mids":[1]}}""")
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.message").value("已有同类任务未完成"))
		jobs.deleteAll()
		send("/api/jobs", """{"type":"FOLLOW_IMPORT","params":{}}""")
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.message").value("缺少 mids"))
		send("/api/jobs", """{"type":"NOPE"}""")
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
		assertEquals(0, jobs.count())
	}

	@Test
	fun listReturnsJobs() {
		val id = create()

		mvc.perform(get("/api/jobs").header(HttpHeaders.HOST, "localhost").header("X-Bili-Follower", "1"))
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(id))
			.andExpect(jsonPath("$[0].status").value("QUEUED"))
	}

	@Test
	fun pauseResumeCancel() {
		val id = create()

		send("/api/jobs/$id:pause").andExpect(status().isOk).andExpect(jsonPath("$.status").value("PAUSED"))
		send("/api/jobs/$id:resume").andExpect(status().isOk).andExpect(jsonPath("$.status").value("QUEUED"))
		send("/api/jobs/$id:cancel")
			.andExpect(status().isOk)
			.andExpect(jsonPath("$.id").value(id))
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.finishedAt").isString)
		send("/api/jobs/$id:cancel")
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.message").value("任务已结束"))
		send("/api/jobs/${id + 1000}:pause")
			.andExpect(status().isBadRequest)
			.andExpect(jsonPath("$.message").value("任务不存在"))
	}

	@Test
	fun requiresClientHeader() {
		mvc.perform(get("/api/jobs").header(HttpHeaders.HOST, "localhost")).andExpect(status().isForbidden)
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
