package io.github.lookoutldz.bilifollower.component.ui

import javax.swing.JOptionPane
import javax.swing.SwingUtilities

/**
 * Tells the user in a dialog that the app could not start because another program uses its port; otherwise the
 * packaged app, which has no terminal, would just disappear. Shown only where the app would have shown an interface:
 * not for `bili-follower.ui=none`, and not in a headless JVM (Spring Boot makes plain `java -jar` runs headless; the
 * native packages turn that off for the app window).
 */
class PortInUseNotice internal constructor(private val dialog: (String) -> Unit) {

	constructor() : this(::showErrorDialog)

	/** Returns whether the dialog was shown. Waits until the user closes it. */
	fun report(port: Int, ui: UiMode, headless: Boolean): Boolean {
		if (ui == UiMode.NONE || headless) return false
		dialog(message(port))
		return true
	}

	internal companion object {
		fun message(port: Int): String =
			"bili-follower 无法启动：端口 $port 已被其他程序占用。\n\n" +
				"请先关闭占用这个端口的程序再打开 bili-follower，或用 --server.port 换一个端口。"

		private fun showErrorDialog(message: String) {
			SwingUtilities.invokeAndWait {
				JOptionPane.showMessageDialog(null, message, "bili-follower", JOptionPane.ERROR_MESSAGE)
			}
		}
	}
}
