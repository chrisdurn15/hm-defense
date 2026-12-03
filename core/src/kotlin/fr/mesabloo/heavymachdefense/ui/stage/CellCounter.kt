package fr.mesabloo.heavymachdefense.ui.stage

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

    private val current = Label("0", Label.LabelStyle().also {
        it.font = fontManager.bitmapFonts[FontManager.STAGE]
    })
    private val max = Label("0", Label.LabelStyle().also {
        it.font = fontManager.bitmapFonts[FontManager.LEVEL]
    })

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

    init {
        this.addActor(this.current.also {
            it.setAlignment(Align.bottomRight)
            it.setSize(55f, it.style.font.capHeight)
            it.setPosition(0f, -4f)
        })
        this.addActor(this.max.also {
            it.setAlignment(Align.bottomLeft)
            it.setSize(46f, it.style.font.capHeight)
            it.setPosition(66f, 1f)
        })

        this.touchable = Touchable.disabled
    }

    override fun act(delta: Float) {
        if (!this.addCellsTask.isScheduled) {
            cellMiningTimer.scheduleTask(this.addCellsTask, 0f, MINING_SPEED)
        }

        this.current.setText(this.currentCells.get().toString())
        this.max.setText(this.maxCells.get().toString())

        super.act(delta)
    }
}