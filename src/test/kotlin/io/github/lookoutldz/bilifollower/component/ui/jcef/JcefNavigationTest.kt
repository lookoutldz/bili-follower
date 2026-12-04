package io.github.lookoutldz.bilifollower.component.ui.jcef

import io.github.lookoutldz.bilifollower.component.ui.LocalPagePolicy
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JcefNavigationTest {

	private val opened = mutableListOf<String>()
	private val navigation = JcefNavigation(LocalPagePolicy(9123)) { opened += it }

	@Test
	fun allowsLocalPages() {
		assertTrue(navigation.allowNavigation("http://localhost:9123/tasks"))
		assertTrue(navigation.allowNavigation("http://127.0.0.1:9123/"))
		assertTrue(navigation.allowNavigation("about:blank"))
		assertEquals(emptyList(), opened)
	}

	@Test
	fun sendsOtherPagesToBrowser() {
		assertFalse(navigation.allowNavigation("https://space.bilibili.com/1"))
		assertEquals(listOf("https://space.bilibili.com/1"), opened)
	}

	@Test
	fun popupsNeverOpenInWindow() {
		navigation.handlePopup("https://www.bilibili.com/video/BV1")
		navigation.handlePopup("http://localhost:9123/")
		assertEquals(listOf("https://www.bilibili.com/video/BV1"), opened)
	}

	@Test
	fun popupWithoutAddressGoesNowhere() {
		navigation.handlePopup("")
		assertEquals(emptyList(), opened)
	}
}
