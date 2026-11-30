package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.entity.Account
import io.github.lookoutldz.bilifollower.repository.AccountRepository
import org.springframework.stereotype.Component
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.ObjectMapper

/** [CredentialStore] backed by the single `account` row (id 1). Cookie values are never logged. */
@Component
class AccountCredentialStore(
	private val accounts: AccountRepository,
	private val mapper: ObjectMapper,
) : CredentialStore {

	override fun cookies(): Map<String, String> =
		accounts.findById(ACCOUNT_ID).map { mapper.readValue(it.cookies, MAP_TYPE) }.orElse(emptyMap())

	override fun save(cookies: Map<String, String>) {
		val json = mapper.writeValueAsString(cookies)
		val existing = accounts.findById(ACCOUNT_ID).orElse(null)
		if (existing != null) {
			existing.cookies = json
			accounts.save(existing)
		} else {
			accounts.save(Account(id = ACCOUNT_ID, mid = 0, uname = "", face = "", cookies = json))
		}
	}

	override fun clear() {
		accounts.deleteById(ACCOUNT_ID)
	}

	override fun csrf(): String? = cookies()["bili_jct"]

	private companion object {
		const val ACCOUNT_ID = 1
		val MAP_TYPE = object : TypeReference<Map<String, String>>() {}
	}
}
