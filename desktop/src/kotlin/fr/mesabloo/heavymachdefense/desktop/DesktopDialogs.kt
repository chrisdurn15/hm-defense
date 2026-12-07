package fr.mesabloo.heavymachdefense.desktop

import com.badlogic.gdx.Gdx
import de.tomgrill.gdxdialogs.core.GDXDialogs
import de.tomgrill.gdxdialogs.core.GDXDialogsSystem
import de.tomgrill.gdxdialogs.core.dialogs.GDXButtonDialog
import de.tomgrill.gdxdialogs.core.dialogs.GDXTextPrompt
import de.tomgrill.gdxdialogs.core.listener.ButtonClickListener
import de.tomgrill.gdxdialogs.core.listener.TextPromptListener
import fr.mesabloo.heavymachdefense.ui.PlatformDialogs

/** The desktop's system dialogs, through gdx-dialogs. */
class DesktopDialogs : PlatformDialogs {
    private val system: GDXDialogs by lazy { GDXDialogsSystem.install() }

    override fun textPrompt(title: String, message: String, onConfirm: (String) -> Unit) {
        system.newDialog(GDXTextPrompt::class.java)
            .setTitle(title)
            .setMessage(message)
            .setTextPromptListener(object : TextPromptListener {
                override fun confirm(text: String) = Gdx.app.postRunnable { onConfirm(text) }
                override fun cancel() {}
            })
            .build()
            .show()
    }

    override fun message(title: String, message: String, button: String) {
        system.newDialog(GDXButtonDialog::class.java)
            .setTitle(title)
            .setMessage(message)
            .addButton(button)
            .build()
            .show()
    }

    override fun confirm(title: String, message: String, no: String, yes: String, onYes: () -> Unit) {
        system.newDialog(GDXButtonDialog::class.java)
            .setTitle(title)
            .setMessage(message)
            .setClickListener(ButtonClickListener { button -> if (button == 1) Gdx.app.postRunnable { onYes() } })
            .addButton(no)
            .addButton(yes)
            .build()
            .show()
    }
}
