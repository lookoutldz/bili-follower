package io.github.lookoutldz.bilifollower.component.ui.jcef

import org.cef.handler.CefKeyboardHandler.CefKeyEvent.EventType
import org.cef.misc.EventFlags
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EditShortcutsTest {

	private val cmd = EventFlags.EVENTFLAG_COMMAND_DOWN
	private val shift = EventFlags.EVENTFLAG_SHIFT_DOWN

	private fun keyDown(modifiers: Int, key: Char) = editCommandFor(EventType.KEYEVENT_RAWKEYDOWN, modifiers, key.code)

	@Test
	fun commandKeysMapToEditCommands() {
		assertEquals(EditCommand.SELECT_ALL, keyDown(cmd, 'A'))
		assertEquals(EditCommand.COPY, keyDown(cmd, 'C'))
		assertEquals(EditCommand.PASTE, keyDown(cmd, 'V'))
		assertEquals(EditCommand.CUT, keyDown(cmd, 'X'))
		assertEquals(EditCommand.UNDO, keyDown(cmd, 'Z'))
		assertEquals(EditCommand.REDO, keyDown(cmd or shift, 'Z'))
	}

	@Test
	fun capsLockDoesNotGetInTheWay() {
		assertEquals(EditCommand.COPY, keyDown(cmd or EventFlags.EVENTFLAG_CAPS_LOCK_ON, 'C'))
	}

	@Test
	fun otherCombinationsAreLeftToThePage() {
		assertNull(keyDown(EventFlags.EVENTFLAG_NONE, 'C'))
		assertNull(keyDown(EventFlags.EVENTFLAG_CONTROL_DOWN, 'C'))
		assertNull(keyDown(cmd or EventFlags.EVENTFLAG_ALT_DOWN, 'C'))
		assertNull(keyDown(cmd or shift, 'C'))
		assertNull(keyDown(cmd, 'F'))
	}

	@Test
	fun onlyTheKeyPressCounts() {
		assertNull(editCommandFor(EventType.KEYEVENT_KEYUP, cmd, 'C'.code))
		assertNull(editCommandFor(EventType.KEYEVENT_CHAR, cmd, 'C'.code))
	}
}
