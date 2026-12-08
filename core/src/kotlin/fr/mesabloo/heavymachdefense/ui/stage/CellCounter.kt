package fr.mesabloo.heavymachdefense.ui.stage

import fr.mesabloo.heavymachdefense.orig.OImageFont
import fr.mesabloo.heavymachdefense.orig.OGfx
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Timer
import fr.mesabloo.heavymachdefense.timers.cellMiningTimer
import fr.mesabloo.heavymachdefense.managers.FontManager
import fr.mesabloo.heavymachdefense.managers.fontManager
import kotlin.reflect.KMutableProperty0
import kotlin.reflect.KProperty0

/**
 * Shows the cells, and mines them: CELLS_PER_SECOND cells per second at first, more with the Cell Research
 * upgrade ([researchMultiplier]).
 */
class CellCounter(
    private val maxCells: KProperty0<Long>,
    private val currentCells: KMutableProperty0<Long>,
    private val researchMultiplier: KProperty0<Float>,
) : Group() {
    companion object {
        /** Seconds between two cells. */
        const val MINING_SPEED = 0.05f

        const val CELLS_PER_SECOND = 1f / MINING_SPEED
    }

    // cells mined but not added yet, since research gives fractions of a cell per tick
    private var pendingCells = 0f

    private val addCellsTask = object : Timer.Task() {
        override fun run() {
            val counter = this@CellCounter
            val cells = counter.currentCells.get()

            if (cells < counter.maxCells.get()) {
                counter.pendingCells += counter.researchMultiplier.get()
                val whole = counter.pendingCells.toLong()
                counter.pendingCells -= whole
                counter.currentCells.set(minOf(cells + whole, counter.maxCells.get()))
            } else {
                counter.pendingCells = 0f
            }
        }
    }

    // -[GuiGame init] on iPhone, in the right column: the cells (NumSet_Stage, pitch 12, alignRate 1) at
    // (60, 438) and the cap (NumSet_Level, its own pitch 9, alignRate 0) at (84, 434), times deviceScale points from
    // the column's anchor: (572, 942) and (596, 938) pixels, which is (48, 11) and (72, 7) from this group's
    // (524, 931)
    private val currentFont = OGfx.tile("NumSet_Stage", 16, 1)?.let { OImageFont(it, 12f, 1f) }
    private val maxFont = OGfx.tile("NumSet_Level", 16, 1)?.let { OImageFont(it, 9f, 0f) }

    override fun draw(batch: Batch, parentAlpha: Float) {
        this.currentFont?.draw(batch, this.currentCells.get(), this.x + 48f, this.y + 11f)
        this.maxFont?.draw(batch, this.maxCells.get(), this.x + 72f, this.y + 7f)
        OGfx.resetBlend(batch)
        batch.setColor(1f, 1f, 1f, 1f)
    }

    init {
        this.touchable = Touchable.disabled
    }

    override fun act(delta: Float) {
        // the cells are produced by the battle (-[GobWorld processGameRule]); this only shows them


        super.act(delta)
    }
}