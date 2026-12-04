package io.github.lookoutldz.bilifollower.component.ui

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PortInUseNoticeTest {

	private val shown = mutableListOf<String>()
	private val notice = PortInUseNotice { shown += it }

	@Test
	fun showsThePortWhereTheAppWouldShowAnInterface() {
		for (ui in listOf(UiMode.AUTO, UiMode.WINDOW, UiMode.BROWSER)) {
			assertTrue(notice.report(8080, ui, headless = false))
		}

		assertEquals(3, shown.size)
		assertTrue(shown.all { "端口 8080 已被其他程序占用" in it })
	}

	@Test
	fun staysQuietWithoutAnInterface() {
		assertFalse(notice.report(8080, UiMode.NONE, headless = false))
		assertFalse(notice.report(8080, UiMode.AUTO, headless = true))

		assertTrue(shown.isEmpty())
	}
}
