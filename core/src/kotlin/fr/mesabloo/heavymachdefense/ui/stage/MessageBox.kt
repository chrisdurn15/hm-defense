package fr.mesabloo.heavymachdefense.ui.stage

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.utils.Align
import fr.mesabloo.heavymachdefense.managers.FontManager
import fr.mesabloo.heavymachdefense.managers.fontManager
import fr.mesabloo.heavymachdefense.orig.OGfx
import fr.mesabloo.heavymachdefense.orig.OSound
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.sin

/**
 * The battle's message box (-[GuiGame setMessage:BG:AutoHide:], -[GuiGame hideMessage] and the message part of
 * -[GuiGame tick]): MessageBox.png (two backgrounds) with a line of text, centred at msgPos (216 points above the
 * screen centre on iPhone: y = 912 pixels). It bounces in for 0.6 s, can hide itself after 10 s, and when hidden
 * flattens away. Texts come from the original's Description table.
 *
 * @param clock the battle's clock (the original reads the world's time)
 */
class MessageBox(private val clock: () -> Float) : Actor() {
    companion object {
        /** msgPos: 216 points above the centre of the 480-point screen, in pixels. */
        const val MSG_Y = (240f + 216f) * 2f

        private val descriptions: Map<String, String> by lazy {
            Json.decodeFromString<List<Map<String, String>>>(
                Gdx.files.internal("data/original/Description_us.json").readString("UTF-8")
            ).associate { (it["Key"] ?: "") to (it["Value"] ?: "") }
        }

        /** -[GlobalInfo getDescription:] */
        fun description(key: String): String = this.descriptions[key] ?: key
    }

    private var text = ""
    private var tileNo = 0
    private var msgTime = 0f
    private var autoHide = false
    private var hiding = false
    private var shown = false
    private var scaleY = 1f
    private val font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]

    init {
        this.touchable = Touchable.disabled
    }

    /** -[GuiGame setMessage:BG:AutoHide:] (sound 6) */
    fun setMessage(text: String, bg: Int, autoHide: Boolean) {
        this.text = text
        this.tileNo = bg
        this.autoHide = autoHide
        this.hiding = false
        this.scaleY = 1f
        this.shown = true
        this.msgTime = this.clock()
        OSound.play(6)
    }

    /** -[GuiGame hideMessage] */
    fun hideMessage() {
        if (this.shown) this.hiding = true
    }

    override fun act(delta: Float) {
        super.act(delta)
        if (!this.shown) return
        val t = this.clock() - this.msgTime
        this.y = if (t <= 0.6f) {
            MSG_Y + abs(sin((t / 0.6f).toDouble() * Math.PI * 3.0).toFloat() * ((0.6f - t) * 16f)) * 2f
        } else {
            if (this.autoHide && t > 10f) this.hideMessage()
            MSG_Y
        }
        if (this.hiding) {
            if (this.scaleY > 0.1f) this.scaleY += (0.09f - this.scaleY) * 0.25f
            else {
                this.shown = false
                this.hiding = false
            }
        }
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        if (!this.shown) return
        val tile = OGfx.tile("MessageBox", 1, 2) ?: return
        val region = tile.region(this.tileNo)
        val w = tile.tileWidth * OGfx.unitsPerTexel(tile)
        val h = tile.tileHeight * OGfx.unitsPerTexel(tile) * this.scaleY
        batch.setColor(1f, 1f, 1f, parentAlpha)
        batch.draw(region, 320f - w / 2f, this.y - h / 2f, w, h)
        if (this.scaleY >= 0.99f && this.font != null) {
            this.font.draw(batch, this.text, 0f, this.y + this.font.capHeight / 2f, 640f, Align.center, false)
        }
    }
}
