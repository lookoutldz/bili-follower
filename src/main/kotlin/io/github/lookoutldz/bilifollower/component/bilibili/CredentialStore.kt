package io.github.lookoutldz.bilifollower.component.bilibili

interface CredentialStore {
	fun cookies(): Map<String, String>
	fun save(cookies: Map<String, String>)
	fun clear()

	/** The `bili_jct` cookie, used as the CSRF token for write calls. */
	fun csrf(): String?
}
