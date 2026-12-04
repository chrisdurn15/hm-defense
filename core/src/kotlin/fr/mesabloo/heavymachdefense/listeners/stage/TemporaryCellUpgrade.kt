package fr.mesabloo.heavymachdefense.listeners.stage

import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import kotlin.reflect.KMutableProperty0

class TemporaryCellUpgrade(
    private val currentCells: KMutableProperty0<Long>,
    private val tempUpgradeCost: KMutableProperty0<Long>,
    private val tempUpgradeCount: KMutableProperty0<Long>
) : ClickListener() {
    companion object {
        // Original GuiGame handleButton: rejects a purchase when count > 4 (0x292ce).
        const val MAX_TEMP_UPGRADES = 5L
    }

    override fun clicked(event: InputEvent?, x: Float, y: Float) {
        val currentCells = this.currentCells.get()
        val tempUpgradeCost = this.tempUpgradeCost.get()

        if (this.tempUpgradeCount.get() < MAX_TEMP_UPGRADES && currentCells >= tempUpgradeCost) {
            this.currentCells.set(currentCells - tempUpgradeCost)
            // NOTE: no need to upgrade `tempUpgradeCost`
            this.tempUpgradeCount.set(this.tempUpgradeCount.get() + 1)
        }
    }
}