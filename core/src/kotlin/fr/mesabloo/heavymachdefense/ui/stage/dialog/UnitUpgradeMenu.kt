package fr.mesabloo.heavymachdefense.ui.stage.dialog

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import fr.mesabloo.heavymachdefense.data.GameSave
import fr.mesabloo.heavymachdefense.data.MachineKind
import fr.mesabloo.heavymachdefense.data.MachineSlot
import fr.mesabloo.heavymachdefense.data.combatData
import fr.mesabloo.heavymachdefense.managers.FontManager
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import fr.mesabloo.heavymachdefense.managers.fontManager
import fr.mesabloo.heavymachdefense.timers.cellMiningTimer
import fr.mesabloo.heavymachdefense.ui.common.CloseButton
import ktx.graphics.color

/**
 * Lets the player spend Cr to upgrade each machine they own, one level at a time (up to level 10),
 * at the original game's prices. The game is paused while it is open.
 *
 * @param onUpgraded called after each upgrade, so the build slots can show the new level
 */
class UnitUpgradeMenu(private val save: GameSave, private val onUpgraded: () -> Unit) :
    Dialog("        ", WindowStyle().also {
        it.background = null
        it.titleFont = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]
    }) {
    private companion object {
        const val MAX_LEVEL = 10
        const val CLOSE = "close"
    }

    private val bg = Image(
        NinePatchDrawable(
            NinePatch(stageAssetsManager.get(StageAssetsManager.Dialog.SYSTEM_MENU_BACKGROUND), 0, 0, 100, 60)
        )
    )

    init {
        this.isModal = true

        this.addActor(this.bg.also {
            it.width = 512f
        })

        this.buttonTable.also {
            it.zIndex = 500
            it.pad(8f).right().padRight(50f).padBottom(14f)
        }
        this.button(CloseButton(), CLOSE)

        this.rebuild()
    }

    private fun font(name: String, color: Color = Color.WHITE) = Label.LabelStyle().also {
        it.font = fontManager.bitmapFonts[name]
        it.fontColor = color
    }

    /** Fills the menu with one row per owned machine. */
    private fun rebuild() {
        val table = this.contentTable
        table.clear()
        table.zIndex = 500
        table.pad(70f, 16f, 0f, 16f)

        table.add(Label("Upgrade Mach", this.font(FontManager.TREBUCHET_MS_BOLD_28_BLUE)))
            .colspan(2).padBottom(8f).row()
        table.add(Label("Credits : ${this.save.credits} cr", this.font(FontManager.TREBUCHET_MS_BOLD_16_WHITE)))
            .colspan(2).padBottom(20f).row()

        val owned = this.save.buildSlots.filterIsInstance<MachineSlot>().map { it.kind }.distinct()
        for (kind in owned) {
            this.addRow(table, kind)
        }

        table.add().padBottom(30f).row()
    }

    private fun addRow(table: Table, kind: MachineKind) {
        val level = (this.save.machineUpgrades[kind] ?: 1).coerceIn(1, MAX_LEVEL)
        val current = combatData.machine(kind, level)
        val isMax = level >= MAX_LEVEL || current.upgradeCost <= 0L

        val description = Table()
        description.add(Label("${kind.machineName}  Lv.$level", this.font(FontManager.TREBUCHET_MS_BOLD_18))).left().row()

        val changes = if (isMax) {
            "Max level"
        } else {
            val next = combatData.machine(kind, level + 1)
            val hp = "HP ${current.hp} > ${next.hp}"
            val damage = if (current.weapon != null && next.weapon != null) {
                "   DMG ${current.weapon.damage.toInt()} > ${next.weapon.damage.toInt()}"
            } else {
                ""
            }
            hp + damage
        }
        description.add(Label(changes, this.font(FontManager.TREBUCHET_MS_BOLD_12_WHITE))).left()

        table.add(description).left().expandX().fillX().padBottom(10f)

        val canAfford = this.save.credits >= current.upgradeCost
        val button = TextButton(if (isMax) "MAX" else "${current.upgradeCost} cr", TextButton.TextButtonStyle().also {
            it.down = TextureRegionDrawable(
                StageAssetsManager.Dialog.unsafeTexture(StageAssetsManager.Dialog.SYSTEM_MENU_BUTTONS, "selected")
            )
            it.up = TextureRegionDrawable(
                StageAssetsManager.Dialog.unsafeTexture(StageAssetsManager.Dialog.SYSTEM_MENU_BUTTONS, "normal")
            )
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]
            it.fontColor = color(0.478f, 1.000f, 0.933f)
            it.disabledFontColor = Color.GRAY
        })
        button.isDisabled = isMax || !canAfford
        button.addListener(object : ClickListener() {
            override fun clicked(event: InputEvent?, x: Float, y: Float) {
                this@UnitUpgradeMenu.upgrade(kind)
            }
        })
        table.add(button).width(160f).padBottom(10f).row()
    }

    private fun upgrade(kind: MachineKind) {
        val level = (this.save.machineUpgrades[kind] ?: 1).coerceIn(1, MAX_LEVEL)
        val cost = combatData.machine(kind, level).upgradeCost

        if (level >= MAX_LEVEL || cost <= 0L || this.save.credits < cost) return

        this.save.credits -= cost
        this.save.machineUpgrades[kind] = level + 1
        this.onUpgraded()

        this.rebuild()
        this.pack()
        this.width = 512f
    }

    override fun act(delta: Float) {
        super.act(delta)

        this.bg.height = this.height
    }

    override fun result(`object`: Any?) {
        super.result(`object`)

        if (`object` == CLOSE) this.hide()
    }

    override fun show(stage: Stage): Dialog {
        cellMiningTimer.pause()

        this.rebuild()
        val dialog = super.show(stage, null)
        dialog.width = 512f
        dialog.setPosition(stage.width / 2f - dialog.width / 2f, stage.height * 3f / 5f - dialog.height / 2f)

        return dialog
    }

    override fun hide() {
        cellMiningTimer.resume()

        super.hide(null)
    }
}
