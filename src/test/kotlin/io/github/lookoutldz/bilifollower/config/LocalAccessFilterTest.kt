package io.github.lookoutldz.bilifollower.config

import org.junit.jupiter.api.Test
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.databind.json.JsonMapper

class LocalAccessFilterTest {

	@RestController
	class ProbeController {
		@GetMapping("/api/probe") fun read(): String = "ok"
		@PostMapping("/api/probe") fun write(): String = "ok"
		@GetMapping("/other") fun other(): String = "ok"
	}

	private fun mvc(devOrigins: List<String> = emptyList()): MockMvc =
		MockMvcBuilders.standaloneSetup(ProbeController())
			.addFilters<org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder>(
				LocalAccessFilter(AppProperties(devOrigins = devOrigins), JsonMapper.builder().build()),
			)
			.build()

	private fun MockHttpServletRequestBuilder.onPort(port: Int, host: String? = "localhost:$port") = apply {
		with { it.apply { localPort = port } }
		if (host != null) header(HttpHeaders.HOST, host)
	}

	private fun MockHttpServletRequestBuilder.client() = header("X-Bili-Follower", "1")

	@Test
	fun legitimatePostPasses() {
		mvc().perform(post("/api/probe").onPort(8080).client().header("Origin", "http://localhost:8080"))
			.andExpect(status().isOk)
	}

	@Test
	fun loopbackIpHostAndOriginPass() {
		mvc().perform(
			post("/api/probe").onPort(8080, "127.0.0.1:8080").client().header("Origin", "http://127.0.0.1:8080"),
		).andExpect(status().isOk)
	}

	@Test
	fun hostIsCaseInsensitive() {
		mvc().perform(get("/api/probe").onPort(8080, "LocalHost:8080")).andExpect(status().isOk)
	}

	@Test
	fun foreignHostIsForbidden() {
		mvc().perform(post("/api/probe").onPort(8080, "evil.com:8080").client())
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
	}

	@Test
	fun wrongPortIsForbidden() {
		mvc().perform(get("/api/probe").onPort(8080, "localhost:9999"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
	}

	@Test
	fun hostWithoutPortOnlyAcceptedOnPort80() {
		mvc().perform(get("/api/probe").onPort(80, "localhost")).andExpect(status().isOk)
		mvc().perform(get("/api/probe").onPort(8080, "localhost"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
	}

	@Test
	fun missingHostHeaderIsForbidden() {
		mvc().perform(get("/api/probe").onPort(8080, null))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
	}

	@Test
	fun lookalikeHostIsForbidden() {
		mvc().perform(get("/api/probe").onPort(8080, "localhost.evil.com:8080"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
	}

	@Test
	fun modifyingMethodWithoutClientHeaderIsForbidden() {
		mvc().perform(post("/api/probe").onPort(8080))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("MISSING_CLIENT_HEADER"))
		mvc().perform(delete("/api/probe").onPort(8080))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("MISSING_CLIENT_HEADER"))
	}

	@Test
	fun clientHeaderWithWrongValueIsForbidden() {
		mvc().perform(post("/api/probe").onPort(8080).header("X-Bili-Follower", "0"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("MISSING_CLIENT_HEADER"))
	}

	@Test
	fun getWithoutClientHeaderPasses() {
		mvc().perform(get("/api/probe").onPort(8080)).andExpect(status().isOk)
	}

	@Test
	fun foreignOriginIsForbidden() {
		mvc().perform(post("/api/probe").onPort(8080).client().header("Origin", "https://evil.com"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"))
	}

	@Test
	fun foreignOriginOnGetIsForbidden() {
		mvc().perform(get("/api/probe").onPort(8080).header("Origin", "https://evil.com"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"))
	}

	@Test
	fun nullOriginIsForbidden() {
		mvc().perform(get("/api/probe").onPort(8080).header("Origin", "null"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"))
	}

	@Test
	fun preflightIsNeverApproved() {
		mvc().perform(
			options("/api/probe").onPort(8080)
				.header("Origin", "https://evil.com")
				.header("Access-Control-Request-Method", "POST")
				.header("Access-Control-Request-Headers", "x-bili-follower"),
		).andExpect(status().isForbidden)
	}

	@Test
	fun checksRunInOrderHostThenHeaderThenOrigin() {
		mvc().perform(post("/api/probe").onPort(8080, "evil.com:8080").header("Origin", "https://evil.com"))
			.andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
		mvc().perform(post("/api/probe").onPort(8080).header("Origin", "https://evil.com"))
			.andExpect(jsonPath("$.code").value("MISSING_CLIENT_HEADER"))
	}

	@Test
	fun nonApiPathsAreFilteredToo() {
		mvc().perform(get("/other").onPort(8080, "evil.com:8080"))
			.andExpect(status().isForbidden).andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
		mvc().perform(get("/index.html").onPort(8080, "evil.com:8080"))
			.andExpect(status().isForbidden).andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
		mvc().perform(get("/other").onPort(8080)).andExpect(status().isOk)
	}

	@Test
	fun encodedAndParameterPathsCannotBypass() {
		mvc().perform(get("/%61pi/probe").onPort(8080, "evil.com:8080"))
			.andExpect(status().isForbidden).andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
		mvc().perform(get("/api;x=1/probe").onPort(8080, "evil.com:8080"))
			.andExpect(status().isForbidden).andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
		mvc().perform(post("/api;x=1/probe").onPort(8080))
			.andExpect(status().isForbidden).andExpect(jsonPath("$.code").value("MISSING_CLIENT_HEADER"))
	}

	@Test
	fun lowercaseMethodWithoutHeaderIsForbidden() {
		mvc().perform(request(HttpMethod.valueOf("patch"), "/api/probe").onPort(8080))
			.andExpect(status().isForbidden).andExpect(jsonPath("$.code").value("MISSING_CLIENT_HEADER"))
	}

	@Test
	fun crossSiteOrSameSiteFetchMetadataIsForbidden() {
		for (value in listOf("cross-site", "same-site")) {
			mvc().perform(get("/api/probe").onPort(8080).header("Sec-Fetch-Site", value))
				.andExpect(status().isForbidden)
				.andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"))
		}
	}

	@Test
	fun sameOriginOrUserInitiatedFetchMetadataPasses() {
		for (value in listOf("same-origin", "none")) {
			mvc().perform(get("/api/probe").onPort(8080).header("Sec-Fetch-Site", value)).andExpect(status().isOk)
		}
	}

	@Test
	fun devOriginsAcceptedOnlyWhenConfigured() {
		val dev = mvc(listOf("http://localhost:5173"))
		dev.perform(post("/api/probe").onPort(8080, "localhost:5173").client().header("Origin", "http://localhost:5173"))
			.andExpect(status().isOk)
		mvc().perform(post("/api/probe").onPort(8080, "localhost:5173").client().header("Origin", "http://localhost:5173"))
			.andExpect(status().isForbidden)
			.andExpect(jsonPath("$.code").value("FORBIDDEN_HOST"))
		mvc().perform(post("/api/probe").onPort(8080).client().header("Origin", "http://localhost:5173"))
			.andExpect(jsonPath("$.code").value("FORBIDDEN_ORIGIN"))
	}
}
