package fr.mesabloo.heavymachdefense.ui.stage

import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import fr.mesabloo.heavymachdefense.orig.OGfx

/**
 * The original's help (GuiHelp, iPhone retina art): opened by -[GobWorld setStage:] on a save's first battle
 * with the game paused, it shows HelpScrMain over a black screen. Taps, measured in quarters of the screen
 * (-[GuiHelp onTap:State:ID:]):
 * - on the main page: the bottom quarter (HELP MENU EXIT) closes the help; anywhere else hides the main page
 *   and shows the current page;
 * - on a page: the left quarter goes to the previous page, the right quarter to the next (pages 1 to 7,
 *   -[GuiHelp setPage:]); otherwise the bottom quarter closes the help and the rest shows the main page again.
 *
 * @param locale "us" or "kr"
 * @param onClose called when the help closes (the battle goes on)
 */
class HelpOverlay(private val locale: String, private val onClose: () -> Unit) : Actor() {
    private var page = 0
    private var mainShown = true

    init {
        this.setBounds(0f, 0f, 640f, 960f)
        this.addListener(object : ClickListener() {
            override fun clicked(event: InputEvent?, x: Float, y: Float) {
                this@HelpOverlay.tap(x, y)
            }
        })
    }

    private fun tap(x: Float, y: Float) {
        val quarterW = this.width * 0.25f
        val quarterH = this.height * 0.25f
        if (this.mainShown) {
            if (y < quarterH) this.close() else this.mainShown = false
            return
        }
        when {
            x < quarterW -> this.setPage(this.page - 1)
            x > this.width - quarterW -> this.setPage(this.page + 1)
            y < quarterH -> this.close()
            else -> this.mainShown = true
        }
    }

    /** -[GuiHelp setPage:]: pages 0 to 6 (HelpScr01 to HelpScr07). */
    private fun setPage(page: Int) {
        this.page = page.coerceIn(0, 6)
    }

    private fun close() {
        this.remove()
        this.onClose()
    }

    private fun texture(name: String): Texture? = OGfx.texture("iPon_${name}_${this.locale}@2x")

    override fun draw(batch: Batch, parentAlpha: Float) {
        batch.setColor(1f, 1f, 1f, parentAlpha)
        val name = if (this.mainShown) "HelpScrMain" else "HelpScr%02d".format(this.page + 1)
        this.texture(name)?.let { batch.draw(it, this.x, this.y, this.width, this.height) }
    }
}
