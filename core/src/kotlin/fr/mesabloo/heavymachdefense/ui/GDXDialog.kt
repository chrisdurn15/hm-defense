package fr.mesabloo.heavymachdefense.ui

/**
 * The system dialogs the remake's save menu uses (name a new save, confirm a delete). These are the remake's own
 * menus, not the original's. Each platform launcher sets [dialogs] before the game starts: the desktop uses
 * gdx-dialogs, the iPhone uses UIAlertController. Callbacks always run on the game's render thread.
 */
interface PlatformDialogs {
    fun textPrompt(title: String, message: String, onConfirm: (String) -> Unit)
    fun message(title: String, message: String, button: String)
    fun confirm(title: String, message: String, no: String, yes: String, onYes: () -> Unit)
}

lateinit var dialogs: PlatformDialogs
