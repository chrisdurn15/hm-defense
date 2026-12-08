package fr.mesabloo.heavymachdefense.listeners.saves

import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.Timer
import fr.mesabloo.heavymachdefense.MainGame
import fr.mesabloo.heavymachdefense.managers.assets.assetManager
import fr.mesabloo.heavymachdefense.managers.assets.buttonAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.startAssetsManager
import fr.mesabloo.heavymachdefense.screens.AbstractScreen
import fr.mesabloo.heavymachdefense.screens.SavesSelectionScreen
import fr.mesabloo.heavymachdefense.screens.StartScreen

class BackToStart(private val screen: SavesSelectionScreen, private val actor: Actor) : ClickListener() {
    private fun startingScreen(game: MainGame) = StartScreen(game, true)

    override fun clicked(event: InputEvent?, x: Float, y: Float) {
        this.actor.removeListener(this)

        startAssetsManager.preload()

        this.screen.addLoadingOverlay({
            // the queue must be empty too: a load of an image already in memory only counts once the queue reaches it,
            // and the old screen's images are released right after the switch
            assetManager.update() &&
            startAssetsManager.isFullyLoaded()
        }) {
            this@BackToStart.screen.background
                .children.forEach { it.remove() }

            (this.changeScreen(startingScreen(this)) as AbstractScreen?)
                ?.addLoadingOverlayEnd()

            Timer.schedule(object: Timer.Task() {
                override fun run() {
                    this@addLoadingOverlay.removeScreen<SavesSelectionScreen>()?.dispose()
                    // the shared button images stay loaded: the next screen uses them too, and unloading them here raced its
                    // show() on slow devices (\"Asset not loaded: common.atlas\")
                }
            }, 0.050f)
        }
    }
}