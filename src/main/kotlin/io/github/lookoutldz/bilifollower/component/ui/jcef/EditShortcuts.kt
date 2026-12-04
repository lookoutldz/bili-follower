package io.github.lookoutldz.bilifollower.component.ui.jcef

import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefKeyboardHandler.CefKeyEvent
import org.cef.handler.CefKeyboardHandler.CefKeyEvent.EventType
import org.cef.handler.CefKeyboardHandlerAdapter
import org.cef.misc.EventFlags

/** An editing command of the page's focused frame. */
internal enum class EditCommand(val run: (CefFrame) -> Unit) {
	UNDO(CefFrame::undo),
	REDO(CefFrame::redo),
	CUT(CefFrame::cut),
	COPY(CefFrame::copy),
	PASTE(CefFrame::paste),
	SELECT_ALL(CefFrame::selectAll),
}

/**
 * The editing command a key press stands for on macOS (⌘A, ⌘C, ⌘V, ⌘X, ⌘Z, ⇧⌘Z), or null for any other key, key
 * release or modifier combination. [keyCode] is the Windows virtual key code JCEF reports.
 */
internal fun editCommandFor(type: EventType, modifiers: Int, keyCode: Int): EditCommand? {
	if (type != EventType.KEYEVENT_RAWKEYDOWN) return null
	val held = modifiers and (EventFlags.EVENTFLAG_COMMAND_DOWN or EventFlags.EVENTFLAG_SHIFT_DOWN or
		EventFlags.EVENTFLAG_CONTROL_DOWN or EventFlags.EVENTFLAG_ALT_DOWN)
	return when (held) {
		EventFlags.EVENTFLAG_COMMAND_DOWN -> when (keyCode) {
			'A'.code -> EditCommand.SELECT_ALL
			'C'.code -> EditCommand.COPY
			'V'.code -> EditCommand.PASTE
			'X'.code -> EditCommand.CUT
			'Z'.code -> EditCommand.UNDO
			else -> null
		}
		EventFlags.EVENTFLAG_COMMAND_DOWN or EventFlags.EVENTFLAG_SHIFT_DOWN -> if (keyCode == 'Z'.code) EditCommand.REDO else null
		else -> null
	}
}

/**
 * Makes the editing shortcuts work in the page on macOS. There they are menu commands, and the app has no Edit menu
 * for Chromium to take them from, so text fields would ignore ⌘C, ⌘V and the like. Handles a shortcut only after the
 * page passed on it; on macOS JCEF does not ask before the page sees a key.
 */
internal object MacEditShortcuts : CefKeyboardHandlerAdapter() {

	override fun onKeyEvent(browser: CefBrowser?, event: CefKeyEvent): Boolean {
		val command = editCommandFor(event.type, event.modifiers, event.windows_key_code) ?: return false
		val frame = browser?.focusedFrame ?: return false
		command.run(frame)
		return true
	}
}
