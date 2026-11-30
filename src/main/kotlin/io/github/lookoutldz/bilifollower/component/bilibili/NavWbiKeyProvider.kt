package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliNav
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * WBI keys from nav (exempt from the gate), cached per UTC day of [clock] and dropped by [invalidate] after a
 * signature failure. Callers must not hold the gate lock: a miss makes a gate call of its own (see
 * [BilibiliHttp.get], which resolves the key before entering the gate).
 */
@Component
class NavWbiKeyProvider(
	private val fetchNav: () -> BiliNav,
	private val clock: Clock,
) : WbiKeyProvider {

	// The auth API depends on BilibiliHttp, which depends on this provider: resolve it lazily.
	@Autowired
	constructor(auth: ObjectProvider<BilibiliAuthApi>, clock: Clock) : this({ auth.getObject().nav() }, clock)

	private class Cached(val day: LocalDate, val key: String)

	private val lock = ReentrantLock()
	private var cached: Cached? = null // guarded by [lock]

	override fun mixinKey(): String = lock.withLock {
		val today = LocalDate.now(clock.withZone(ZoneOffset.UTC))
		cached?.takeIf { it.day == today }?.key ?: load().also { cached = Cached(today, it) }
	}

	override fun invalidate() {
		lock.withLock { cached = null }
	}

	private fun load(): String {
		val img = fetchNav().wbiImg
		val imgKey = img?.imgUrl?.let(::keyOf)
		val subKey = img?.subUrl?.let(::keyOf)
		if (imgKey.isNullOrEmpty() || subKey.isNullOrEmpty()) throw BilibiliApiException(0, "B 站没有返回 WBI 密钥")
		return WbiSigner.mixinKey(imgKey, subKey)
	}

	/** File name without extension. */
	private fun keyOf(url: String): String = url.substringAfterLast('/').substringBeforeLast('.')
}
