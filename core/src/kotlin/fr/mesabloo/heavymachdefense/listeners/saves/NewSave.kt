package fr.mesabloo.heavymachdefense.listeners.saves

import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import fr.mesabloo.heavymachdefense.data.GameSave
import fr.mesabloo.heavymachdefense.screens.SavesSelectionScreen
import fr.mesabloo.heavymachdefense.ui.dialogs
import java.util.*

class NewSave(private val screen: SavesSelectionScreen) : ClickListener() {
    override fun clicked(event: InputEvent?, x: Float, y: Float) {
        if (this.screen.numberOfSaves < 5) {
            dialogs.textPrompt("Heavy MACH: Defense", "Enter your username") { text ->
                val save = GameSave(creationDate = Date(), lastAccessedDate = Date())
                save.name = text

                screen.addSave(save)
            }
        } else {
            dialogs.message("Heavy MACH: Defense", "Not enough slots to create a new save", "Ok")
        }
    }
}
