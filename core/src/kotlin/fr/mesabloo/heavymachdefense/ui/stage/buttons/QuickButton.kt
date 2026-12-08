package fr.mesabloo.heavymachdefense.ui.stage.buttons

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import fr.mesabloo.heavymachdefense.orig.OGfx

/**
 * One of the bar's two quick buttons, -[GuiGame init] on iPhone: a QobButton on QuickBtn.png (getUniTile, so
 * iPon_QuickBtn@2x on a retina iPhone, 2 x 2 tiles), tile [tileNo] and, while pressed, its release tile
 * ([tileNo] + 1, -[QobButton initWithTile:TileNo:] / setReleaseTileNo:).
 *
 * The actor is the button's touch area (setBoundWidth:Height:, points) centred on its position; the tile is drawn
 * centred on it too. QobButton's push and release bounce (pushDepth, releaseHeight) is not ported.
 *
 * @param boundWidth the touch area in points
 */
open class QuickButton(private val tileNo: Int, boundWidth: Float, boundHeight: Float) : Actor() {
    private val tile = OGfx.tile("iPon_QuickBtn@2x", 2, 2)
    private val pressed = ClickListener()

    init {
        this.setSize(boundWidth * OGfx.unitsPerPoint, boundHeight * OGfx.unitsPerPoint)
        this.addListener(this.pressed)
    }

    /** Places the button's centre, in screen units. */
    fun setCenter(x: Float, y: Float) = this.setPosition(x - this.width / 2f, y - this.height / 2f)

    override fun draw(batch: Batch, parentAlpha: Float) {
        val tile = this.tile ?: return
        val no = if (this.pressed.isVisualPressed) this.tileNo + 1 else this.tileNo
        OGfx.draw(batch, tile, no, this.x + this.width / 2f, this.y + this.height / 2f, alpha = parentAlpha * this.color.a)
        OGfx.resetBlend(batch)
        batch.setColor(1f, 1f, 1f, 1f)
    }
}

/** QuickBtn tile 0 (MENU): bound 120 x 50 points. */
class MenuButton : QuickButton(0, 120f, 50f)

/** QuickBtn tile 2 (BASE UPGRADE): bound 80 x 22 points. */
class BaseUpgradeButton : QuickButton(2, 80f, 22f)
