package fr.mesabloo.heavymachdefense.listeners.stage

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.ui.Dialog
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.Timer
import fr.mesabloo.heavymachdefense.MainGame
import fr.mesabloo.heavymachdefense.data.GameSave
import fr.mesabloo.heavymachdefense.managers.assets.assetManager
import fr.mesabloo.heavymachdefense.managers.assets.buttonAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.startAssetsManager
import fr.mesabloo.heavymachdefense.screens.AbstractScreen
import fr.mesabloo.heavymachdefense.screens.StageScreen
import fr.mesabloo.heavymachdefense.screens.StartScreen
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ktx.preferences.flush
import ktx.preferences.set

class SaveAndExitStage(private val screen: StageScreen, private val dialog: Dialog) : ClickListener() {
    private fun startScreen(game: MainGame) = StartScreen(game, true)

    override fun clicked(event: InputEvent?, x: Float, y: Float) {
        this.dialog.hide()

        val prefs = Gdx.app.getPreferences(GameSave.PREFERENCES_PATH)

        val save = this.screen.save

        prefs.flush {
            this[this@SaveAndExitStage.screen.saveIndex.toString()] = Json.encodeToString(save)
        }

        startAssetsManager.preload()
        this.screen.addLoadingOverlay({
            // the queue must be empty too: a load of an image already in memory only counts once the queue reaches it,
            // and the old screen's images are released right after the switch
            assetManager.update() &&
            startAssetsManager.isFullyLoaded()
        }) {
            (this.changeScreen(startScreen(this)) as AbstractScreen?)
                ?.addLoadingOverlayEnd()

            Timer.schedule(object : Timer.Task() {
                override fun run() {
                    this@addLoadingOverlay.removeScreen<StageScreen>()?.dispose()

                    // the shared button images stay loaded: the next screen uses them too, and unloading them here raced its

                    // show() on slow devices (\"Asset not loaded: common.atlas\")
                }
            }, 0.050f)
        }
    }
}