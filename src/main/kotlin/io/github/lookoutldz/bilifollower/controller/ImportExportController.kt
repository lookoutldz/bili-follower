package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.ExportFile
import io.github.lookoutldz.bilifollower.dto.ImportPreviewResponse
import io.github.lookoutldz.bilifollower.service.ExportService
import io.github.lookoutldz.bilifollower.service.ImportService
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.multipart.MultipartFile
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@RestController
class ImportExportController(
	private val exports: ExportService,
	private val imports: ImportService,
) {

	@GetMapping("/api/export")
	fun export(): ResponseEntity<ExportFile> {
		val file = exports.export()
		// The user's local time, not UTC: the name tells them when they exported.
		val name = "bili-follower-${FILE_TIME.format(file.exportedAt.atZone(ZoneId.systemDefault()))}.json"
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_JSON)
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
			.body(file)
	}

	/** Parses the upload and compares it with the local followings; writes nothing. */
	@PostMapping("/api/import/preview")
	fun preview(@RequestParam("file") file: MultipartFile): ImportPreviewResponse = imports.preview(file.bytes)

	private companion object {
		val FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")
	}
}
