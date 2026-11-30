package io.github.lookoutldz.bilifollower.controller

import io.github.lookoutldz.bilifollower.dto.MeResponse
import io.github.lookoutldz.bilifollower.dto.QrCodeResponse
import io.github.lookoutldz.bilifollower.dto.QrStatusResponse
import io.github.lookoutldz.bilifollower.exception.NotLoggedInException
import io.github.lookoutldz.bilifollower.service.AuthService
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/auth")
class AuthController(private val auth: AuthService) {

	@PostMapping("/qrcode")
	fun createQr(): QrCodeResponse = auth.createQr()

	@GetMapping("/qrcode/{key}")
	fun poll(@PathVariable key: String): QrStatusResponse = auth.poll(key)

	@GetMapping("/me")
	fun me(): MeResponse = auth.me() ?: throw NotLoggedInException()

	@PostMapping("/logout")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	fun logout() = auth.logout()
}
