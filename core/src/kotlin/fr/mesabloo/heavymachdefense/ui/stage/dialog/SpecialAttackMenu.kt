package fr.mesabloo.heavymachdefense.ui.stage.dialog

import fr.mesabloo.heavymachdefense.orig.OSound

import fr.mesabloo.heavymachdefense.data.SpecialSlot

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
import fr.mesabloo.heavymachdefense.data.SpecialKind
import fr.mesabloo.heavymachdefense.data.combatData
import fr.mesabloo.heavymachdefense.managers.FontManager
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import fr.mesabloo.heavymachdefense.managers.fontManager
import fr.mesabloo.heavymachdefense.timers.cellMiningTimer
import fr.mesabloo.heavymachdefense.ui.common.CloseButton
import ktx.graphics.color

/**
 * The special attack shop, like the original's: buy uses of each special attack with Cr (one use per
 * purchase), and upgrade them with Cr. Prices come from the original's tables. The game is paused while
 * it is open.
 */
class SpecialAttackMenu(private val save: GameSave, private val onChanged: () -> Unit = {}) :
    Dialog("        ", WindowStyle().also {
        it.background = null
        it.titleFont = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]
    }) {
    private companion object {
        /** The frame image is 512 pixels wide: the rows must fit inside it. */
        const val DIALOG_WIDTH = 512f
        const val BUTTON_WIDTH = 96f
        const val CLOSE = "close"

        val NAMES = mapOf(
            SpecialKind.AIRSTRIKE_BOMB to "Air-strike Bomb",
            SpecialKind.AIRSTRIKE_MISSILE to "Air-strike Missile",
            SpecialKind.AIRSTRIKE_NUKE to "Air-strike Nuclear",
            SpecialKind.AIRSTRIKE_EMP to "Air-strike EMP Shock",
            SpecialKind.CROSSFIRE_MISSILE to "Crossfire Missile",
        )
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

    private fun style(font: String, color: Color = Color.WHITE) = Label.LabelStyle().also {
        it.font = fontManager.bitmapFonts[font]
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

    private fun level(kind: SpecialKind): Int =
        (this.save.specialUpgrades[kind] ?: 1).coerceIn(1, combatData.specialMaxLevel(kind))

    private fun rebuild() {
        val table = this.contentTable
        table.clear()
        table.zIndex = 500
        table.pad(70f, 28f, 0f, 28f)

        table.add(Label("Special Attack", this.style(FontManager.TREBUCHET_MS_BOLD_28_BLUE)))
            .colspan(3).padBottom(8f).row()
        table.add(Label("Credits : ${this.save.credits} cr", this.style(FontManager.TREBUCHET_MS_BOLD_16_WHITE)))
            .colspan(3).padBottom(20f).row()

        // only the special attacks the save owns (GlobalInfo listBuyAttackSet), in the order they were got
        for (kind in this.save.ownedSpecials) {
            if (combatData.specials[kind] == null) continue
            this.addRow(table, kind)
        }

        table.add().padBottom(30f).row()
    }

    private fun addRow(table: Table, kind: SpecialKind) {
        val level = this.level(kind)
        val maxLevel = combatData.specialMaxLevel(kind)
        val stats = combatData.special(kind, level)
        val weapon = stats.weapon
        val owned = this.save.specialCount[kind] ?: 0

        val description = Table()
        description.add(Label("${NAMES[kind]}  Lv.$level/$maxLevel", this.style(FontManager.TREBUCHET_MS_BOLD_16_WHITE)))
            .left().row()
        val effect = if (kind == SpecialKind.AIRSTRIKE_EMP) {
            "DMG ${weapon.damage.toInt()}  Radius ${weapon.splashRange.toInt()}  Stun ${weapon.special1.toInt()}s"
        } else {
            "DMG ${weapon.damage.toInt()} x${weapon.shotCount}  Radius ${weapon.splashRange.toInt()}"
        }
        description.add(Label("$effect   Owned: $owned", this.style(FontManager.TREBUCHET_MS_BOLD_12_WHITE))).left()
        table.add(description).left().expandX().fillX().padBottom(10f)

        table.add(this.button("Buy ${stats.cost} cr", this.save.credits >= stats.cost) {
            this.buy(kind)
        }).width(BUTTON_WIDTH).padBottom(10f).padRight(4f)

        val isMax = level >= maxLevel || stats.upgradeCost <= 0L
        table.add(this.button(if (isMax) "MAX" else "Up ${stats.upgradeCost} cr", !isMax && this.save.credits >= stats.upgradeCost) {
            this.upgrade(kind)
        }).width(BUTTON_WIDTH).padBottom(10f).padRight(4f)

        // -[DlgSpecialAttack installAttack:] / uninstallAttack: (sounds 21 and 22)
        val slot = SpecialSlot(kind)
        val installed = Equipment.isInstalled(this.save, slot)
        table.add(this.button(if (installed) "Uninstall" else "Install", installed || Equipment.canInstall(this.save, slot)) {
            if (installed) {
                Equipment.uninstall(this.save, slot)
                OSound.play(22)
            } else {
                Equipment.install(this.save, slot)
                OSound.play(21)
            }
            this.refresh()
        }).width(BUTTON_WIDTH).padBottom(10f).row()
    }

    private fun buy(kind: SpecialKind) {
        val cost = combatData.special(kind, this.level(kind)).cost
        if (this.save.credits < cost) return

        this.save.credits -= cost
        this.save.specialCount[kind] = (this.save.specialCount[kind] ?: 0) + 1
        OSound.play(23) // -[DlgSpecialAttack buyAttack:Cost:]
        this.refresh()
    }

    private fun upgrade(kind: SpecialKind) {
        val level = this.level(kind)
        val cost = combatData.special(kind, level).upgradeCost
        if (level >= combatData.specialMaxLevel(kind) || cost <= 0L || this.save.credits < cost) return

        this.save.credits -= cost
        this.save.specialUpgrades[kind] = level + 1
        OSound.play(26) // -[DlgSpecialAttack upgradeAttack:Cost:]
        this.refresh()
    }

    private fun refresh() {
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
