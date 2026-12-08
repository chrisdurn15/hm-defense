package fr.mesabloo.heavymachdefense.ui.stage.dialog

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.NinePatch
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import fr.mesabloo.heavymachdefense.listeners.stage.SaveAndExitStage
import fr.mesabloo.heavymachdefense.managers.FontManager
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import fr.mesabloo.heavymachdefense.managers.fontManager
import fr.mesabloo.heavymachdefense.screens.StageScreen
import fr.mesabloo.heavymachdefense.timers.cellMiningTimer
import ktx.graphics.color

/**
 * The popup shown when a stage ends, like the original's summary: kills, losses, play time, and on a
 * win the stage clear bonus and the reward (-[DlgSummary addNewMach] / addNewItem: a picture of the new unit, or
 * an icon per special attack use won). Its button saves the game and leaves the stage.
 *
 * @param title "Stage Clear" or "Stage Failed"
 * @param lines the summary, one line each
 */
class StageResult(screen: StageScreen, title: String, lines: List<String>, reward: com.badlogic.gdx.scenes.scene2d.ui.Table? = null) :
    Dialog("        ", WindowStyle().also {
        it.background = null
        it.titleFont = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]
    }) {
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

        this.contentTable.also { table ->
            table.zIndex = 500
            table.pad(70f, 8f, 20f, 8f)

            table.add(Label(title, Label.LabelStyle().also {
                it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_28_BLUE]
            })).padBottom(24f).row()

            for (line in lines) {
                table.add(Label(line, Label.LabelStyle().also {
                    it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]
                    it.fontColor = Color.WHITE
                })).padBottom(8f).row()
            }

            reward?.let { table.add(it).padTop(16f).row() }

            table.add(TextButton("Save & Continue", TextButton.TextButtonStyle().also {
                it.down = TextureRegionDrawable(
                    StageAssetsManager.Dialog.unsafeTexture(StageAssetsManager.Dialog.SYSTEM_MENU_BUTTONS, "selected")
                )
                it.up = TextureRegionDrawable(
                    StageAssetsManager.Dialog.unsafeTexture(StageAssetsManager.Dialog.SYSTEM_MENU_BUTTONS, "normal")
                )
                it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]
                it.fontColor = color(0.478f, 1.000f, 0.933f)
            }).also {
                it.addListener(SaveAndExitStage(screen, this))
            }).padTop(24f).padBottom(40f).row()
        }
    }

    override fun act(delta: Float) {
        super.act(delta)

        this.bg.height = this.height
    }

    override fun show(stage: Stage): Dialog {
        cellMiningTimer.pause()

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
