package fr.mesabloo.heavymachdefense.ui.stage.dialog

import fr.mesabloo.heavymachdefense.orig.OSound

import fr.mesabloo.heavymachdefense.data.Slot

import fr.mesabloo.heavymachdefense.data.Equipment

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
 * The original's equipment for build sets (-[DlgUpgradeEquip refreshMachButtons], -[DlgUpgradeItem
 * initWithBuildSet:], -[DlgBuildMach upgradeMach:] / installMach: / uninstallMach:): every owned unit and turret
 * set, its level, an upgrade for Cr (the current level's UpgCost, up to the set's last level, sound 25) and an
 * Install / Uninstall button (sounds 21 and 22; at most 7 sets installed). The game is paused while it is open.
 *
 * @param onChanged called after each change, so the battle's build slots can follow
 */
class UnitUpgradeMenu(private val save: GameSave, private val onChanged: () -> Unit) :
    Dialog("        ", WindowStyle().also {
        it.background = null
        it.titleFont = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]
    }) {
    private companion object {
        /** The frame image is 512 pixels wide: the rows must fit inside it. */
        const val DIALOG_WIDTH = 512f
        const val BUTTON_WIDTH = 110f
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
            it.width = DIALOG_WIDTH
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

    private fun button(text: String, enabled: Boolean, onClick: () -> Unit): TextButton =
        TextButton(text, TextButton.TextButtonStyle().also {
            it.down = TextureRegionDrawable(
                StageAssetsManager.Dialog.unsafeTexture(StageAssetsManager.Dialog.SYSTEM_MENU_BUTTONS, "selected")
            )
            it.up = TextureRegionDrawable(
                StageAssetsManager.Dialog.unsafeTexture(StageAssetsManager.Dialog.SYSTEM_MENU_BUTTONS, "normal")
            )
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_16_WHITE]
            it.fontColor = color(0.478f, 1.000f, 0.933f)
            it.disabledFontColor = Color.GRAY
        }).also {
            it.isDisabled = !enabled
            it.addListener(object : ClickListener() {
                override fun clicked(event: InputEvent?, x: Float, y: Float) {
                    if (!it.isDisabled) onClick()
                }
            })
        }

    /** Fills the menu with one row per owned build set. */
    private fun rebuild() {
        val table = this.contentTable
        table.clear()
        table.zIndex = 500
        table.pad(70f, 28f, 0f, 28f)

        table.add(Label("Upgrade Mach", this.font(FontManager.TREBUCHET_MS_BOLD_28_BLUE)))
            .colspan(3).padBottom(8f).row()
        table.add(Label("Credits : ${this.save.credits} cr    Installed : ${this.save.buildSlots.size}/${Equipment.MAX_INSTALLED}",
            this.font(FontManager.TREBUCHET_MS_BOLD_16_WHITE)))
            .colspan(3).padBottom(20f).row()

        for (slot in Equipment.ownedBuilds(this.save)) {
            this.addRow(table, slot)
        }

        table.add().padBottom(30f).row()
    }

    private fun addRow(table: Table, slot: Slot) {
        val name = Equipment.nameOf(slot) ?: return
        val maxLevel = Equipment.maxLevel(name)
        val level = Equipment.level(this.save, slot).coerceIn(1, maxLevel.coerceAtLeast(1))
        val cost = Equipment.upgradeCost(name, level)
        val isMax = level >= maxLevel

        table.add(Label("$name  Lv.$level/$maxLevel", this.font(FontManager.TREBUCHET_MS_BOLD_16_WHITE)))
            .left().expandX().fillX().padBottom(10f)

        table.add(this.button(if (isMax) "MAX" else "Up $cost cr", !isMax && this.save.credits >= cost) {
            this.upgrade(slot)
        }).width(BUTTON_WIDTH).padBottom(10f).padRight(4f)

        val installed = Equipment.isInstalled(this.save, slot)
        table.add(this.button(if (installed) "Uninstall" else "Install", installed || Equipment.canInstall(this.save, slot)) {
            if (installed) {
                Equipment.uninstall(this.save, slot)
                OSound.play(22)
            } else {
                Equipment.install(this.save, slot)
                OSound.play(21)
            }
            this.changed()
        }).width(BUTTON_WIDTH).padBottom(10f).row()
    }

    /** -[DlgBuildMach upgradeMach:] */
    private fun upgrade(slot: Slot) {
        val name = Equipment.nameOf(slot) ?: return
        val level = Equipment.level(this.save, slot)
        val cost = Equipment.upgradeCost(name, level)
        if (level >= Equipment.maxLevel(name) || this.save.credits < cost) return

        Equipment.setLevel(this.save, slot, level + 1)
        this.save.credits -= cost
        OSound.play(25)
        this.changed()
    }

    private fun changed() {
        this.onChanged()
        this.rebuild()
        this.pack()
        this.width = DIALOG_WIDTH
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
        dialog.width = DIALOG_WIDTH
        dialog.setPosition(stage.width / 2f - dialog.width / 2f, stage.height * 3f / 5f - dialog.height / 2f)

        return dialog
    }

    override fun hide() {
        cellMiningTimer.resume()

        super.hide(null)
    }
}
