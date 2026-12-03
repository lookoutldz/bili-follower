package io.github.lookoutldz.bilifollower.component.ui

import kotlin.math.min

/** The app window's initial content size and its minimum size, in the screen's logical pixels. */
data class WindowSize(val width: Double, val height: Double, val minWidth: Double, val minHeight: Double)

private const val PREFERRED_WIDTH = 1280.0
private const val PREFERRED_HEIGHT = 820.0
private const val MIN_WIDTH = 960.0
private const val MIN_HEIGHT = 640.0
private const val SCREEN_SHARE = 0.9

/**
 * Fits the window into a screen whose usable area (without menu bar or taskbar) is [screenWidth] × [screenHeight]:
 * the preferred size where it fits, otherwise most of the screen, so the title bar never ends up off screen.
 */
fun fitWindowSize(screenWidth: Double, screenHeight: Double) = WindowSize(
	width = min(PREFERRED_WIDTH, screenWidth * SCREEN_SHARE),
	height = min(PREFERRED_HEIGHT, screenHeight * SCREEN_SHARE),
	minWidth = min(MIN_WIDTH, screenWidth),
	minHeight = min(MIN_HEIGHT, screenHeight),
)
