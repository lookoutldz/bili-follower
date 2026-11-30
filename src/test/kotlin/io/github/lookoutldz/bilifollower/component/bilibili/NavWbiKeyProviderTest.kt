package io.github.lookoutldz.bilifollower.component.bilibili

import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliNav
import io.github.lookoutldz.bilifollower.component.bilibili.dto.BiliWbiImg
import io.github.lookoutldz.bilifollower.exception.BilibiliApiException
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NavWbiKeyProviderTest {

	private class MutableClock(var now: Instant) : Clock() {
		override fun getZone(): ZoneId = ZoneOffset.UTC
		override fun withZone(zone: ZoneId?): Clock = this
		override fun instant(): Instant = now
	}

	private val clock = MutableClock(Instant.parse("2026-11-30T10:00:00Z"))
	private var calls = 0
	private var nav = BiliNav(
		isLogin = true,
		wbiImg = BiliWbiImg(
			imgUrl = "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
			subUrl = "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png",
		),
	)
	private val provider = NavWbiKeyProvider({ calls++; nav }, clock)

	@Test
	fun `derives the mixin key from the nav file names`() {
		assertEquals("ea1db124af3c7062474693fa704f4ff8", provider.mixinKey())
	}

	@Test
	fun `a second call on the same UTC day does not request nav again`() {
		provider.mixinKey()
		clock.now = Instant.parse("2026-11-30T23:59:59Z")
		provider.mixinKey()
		assertEquals(1, calls)
	}

	@Test
	fun `a new UTC day requests nav again`() {
		provider.mixinKey()
		clock.now = Instant.parse("2026-12-01T00:00:00Z")
		provider.mixinKey()
		assertEquals(2, calls)
	}

	@Test
	fun `invalidate forces a refetch`() {
		provider.mixinKey()
		provider.invalidate()
		provider.mixinKey()
		assertEquals(2, calls)
	}

	@Test
	fun `missing wbi_img is an api error and is not cached`() {
		nav = BiliNav(isLogin = false)
		assertFailsWith<BilibiliApiException> { provider.mixinKey() }
		assertFailsWith<BilibiliApiException> { provider.mixinKey() }
		assertEquals(2, calls)
	}
}
