package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.component.ui.UiManager
import io.github.lookoutldz.bilifollower.dto.ExportFile
import io.github.lookoutldz.bilifollower.dto.ImportPreviewResponse
import io.github.lookoutldz.bilifollower.dto.SaveExportResponse
import io.github.lookoutldz.bilifollower.exception.BadRequestException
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
import tools.jackson.databind.ObjectMapper
import java.io.IOException
import java.nio.file.Files

@RestController
class ImportExportController(
	private val exports: ExportService,
	private val imports: ImportService,
	private val ui: UiManager,
	private val objectMapper: ObjectMapper,
) {

	@GetMapping("/api/export")
	fun export(): ResponseEntity<ExportFile> {
		val file = exports.export()
		val name = exports.fileName(file)
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_JSON)
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
			.body(file)
	}

	/** Window mode only: asks where to save, then writes the export there. 204 when the user cancels. */
	@PostMapping("/api/export:save")
	fun save(): ResponseEntity<SaveExportResponse> {
		val file = exports.export()
		val target = ui.chooseSaveFile(exports.fileName(file)) ?: return ResponseEntity.noContent().build()
		try {
			Files.write(target, objectMapper.writeValueAsBytes(file))
		} catch (e: IOException) {
			throw BadRequestException("无法写入 $target")
		}
		return ResponseEntity.ok(SaveExportResponse(target.toAbsolutePath().toString()))
	}

	/** Parses the upload and compares it with the local followings; writes nothing. */
	@PostMapping("/api/import/preview")
	fun preview(@RequestParam("file") file: MultipartFile): ImportPreviewResponse = imports.preview(file.bytes)
}
