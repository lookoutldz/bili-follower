package io.github.lookoutldz.bilifollower.component.ui

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class WindowSizeTest {

	@Test
	fun largeScreenGetsThePreferredSize() {
		assertEquals(WindowSize(1280.0, 820.0, 960.0, 640.0), fitWindowSize(2560.0, 1400.0))
	}

	@Test
	fun smallScreenGetsNinetyPercentOfItsVisibleArea() {
		// 1920×1080 at 150 % scaling, minus the taskbar.
		val size = fitWindowSize(1280.0, 680.0)

		assertEquals(WindowSize(1152.0, 612.0, 960.0, 640.0), size)
	}

	@Test
	fun minimumSizeNeverExceedsTheScreen() {
		val size = fitWindowSize(800.0, 600.0)

		assertEquals(WindowSize(720.0, 540.0, 800.0, 600.0), size)
	}
}
