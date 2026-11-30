package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.entity.Account
import io.github.lookoutldz.bilifollower.repository.AccountRepository
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull

@SpringBootTest
class AccountCredentialStoreTest @Autowired constructor(
	private val store: AccountCredentialStore,
	private val accounts: AccountRepository,
) {

	@Test
	fun roundTripKeepsOtherFieldsAndClears() {
		store.clear()
		assertEquals(emptyMap(), store.cookies())
		assertNull(store.csrf())

		store.save(mapOf("SESSDATA" to "a", "bili_jct" to "tok"))
		assertEquals("tok", store.csrf())
		assertEquals(0L, accounts.findById(1).get().mid)

		accounts.save(accounts.findById(1).get().also { it.mid = 42; it.uname = "me" })
		store.save(mapOf("bili_jct" to "new"))
		val account: Account = accounts.findById(1).get()
		assertEquals(42L, account.mid)
		assertEquals("me", account.uname)
		assertEquals(mapOf("bili_jct" to "new"), store.cookies())

		store.clear()
		assertEquals(emptyMap(), store.cookies())
	}

	companion object {
		private val dataDir = Files.createTempDirectory("bili-follower-cred-test")

		@JvmStatic
		@DynamicPropertySource
		fun properties(registry: DynamicPropertyRegistry) {
			registry.add("bili-follower.data-dir") { dataDir.toString() }
		}
	}
}
