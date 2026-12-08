package fr.mesabloo.heavymachdefense

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.BufferUtils
import com.badlogic.gdx.utils.ScreenUtils
import fr.mesabloo.heavymachdefense.data.GameSave
import fr.mesabloo.heavymachdefense.listeners.saves.SelectOrLoadSave
import fr.mesabloo.heavymachdefense.listeners.stage.SaveAndExitStage
import fr.mesabloo.heavymachdefense.listeners.stage_selection.SelectOrLoadStage
import fr.mesabloo.heavymachdefense.listeners.start.StartOnClick
import fr.mesabloo.heavymachdefense.screens.AbstractScreen
import fr.mesabloo.heavymachdefense.screens.SavesSelectionScreen
import fr.mesabloo.heavymachdefense.screens.StageScreen
import fr.mesabloo.heavymachdefense.screens.StageSelectionScreen
import fr.mesabloo.heavymachdefense.screens.StartScreen
import java.util.Date

/**
 * An automatic play-through for testing on GitHub's servers (desktop under Xvfb, and the iPhone simulator):
 * start, make a save, play stage 1 (build units, open the menus), win it, Save & Continue, then start stage 2.
 * It takes screenshots on the way and logs each step, so a crash shows where it happened.
 *
 * Only on when the file `selftest.flag` is next to the assets: the CI test builds add it, normal builds never do.
 * Output: `selftest/` in libGDX's local storage (desktop: the working directory; iPhone: Library/local).
 */
object SelfTest {
    val enabled: Boolean by lazy { Gdx.files.internal("selftest.flag").exists() }

    private class Step(val name: String, val ready: (MainGame) -> Boolean, val wait: Float, val run: (MainGame) -> Unit)

    private val steps = mutableListOf<Step>()
    private var index = 0
    private var readySince = -1f
    private var clock = 0f
    private var stepStart = 0f
    private var shotCount = 0

    private fun log(message: String) {
        Gdx.app.log("SELFTEST", message)
        Gdx.files.local("selftest/log.txt").writeString("[%.1f] %s\n".format(this.clock, message), true)
    }

    private fun current(game: MainGame) = game.`access$currentScreen` as? AbstractScreen

    private inline fun <reified T : AbstractScreen> on(game: MainGame): Boolean =
        current(game).let { it is T && !it.isLoading }

    private fun step(name: String, wait: Float = 0.5f, ready: (MainGame) -> Boolean = { true }, run: (MainGame) -> Unit) {
        this.steps.add(Step(name, ready, wait, run))
    }

    private fun shot(name: String) = step("screenshot $name", 0.2f) {
        val w = Gdx.graphics.backBufferWidth
        val h = Gdx.graphics.backBufferHeight
        val pixels = ScreenUtils.getFrameBufferPixels(0, 0, w, h, true)
        // opaque, so the PNG shows what is on screen
        for (i in 3 until pixels.size step 4) pixels[i] = 255.toByte()
        val pixmap = Pixmap(w, h, Pixmap.Format.RGBA8888)
        BufferUtils.copy(pixels, 0, pixmap.pixels, pixels.size)
        this.shotCount += 1
        PixmapIO.writePNG(Gdx.files.local("selftest/%02d-%s.png".format(this.shotCount, name)), pixmap)
        pixmap.dispose()
    }

    /** Every actor under [root], depth first. */
    private fun actors(root: Actor): Sequence<Actor> = sequence {
        yield(root)
        if (root is Group) for (child in root.children.toList()) yieldAll(actors(child))
    }

    /** Fires the click listeners of the given class (as a tap at (x, y) in the actor) on the first actor that has one. */
    private inline fun <reified L : ClickListener> click(screen: AbstractScreen, nth: Int = 0, x: Float = 0f, y: Float = 0f): Boolean {
        val found = actors(screen.ui.root).flatMap { actor -> actor.listeners.toList().filterIsInstance<L>().map { actor to it } }
            .drop(nth).firstOrNull() ?: return false
        val (actor, listener) = found
        listener.clicked(InputEvent().also { it.listenerActor = actor; it.target = actor }, x, y)
        return true
    }

    private fun stage(game: MainGame) = current(game) as StageScreen

    /** Logs what the save preferences hold (and what the saves screen made of them). */
    private fun dumpSaves(where: String, screen: SavesSelectionScreen?) {
        val prefs = Gdx.app.getPreferences(GameSave.PREFERENCES_PATH)
        val keys = prefs.get().keys.sorted()
        this.log("saves $where: keys $keys, count ${prefs.getInteger("count", -1)}")
        for (key in keys) {
            val value = prefs.get()[key]?.toString() ?: "null"
            this.log("  $key = (${value.length} chars) ${value.take(160)}")
        }
        if (screen != null) this.log("  the screen shows ${screen.numberOfSaves} save(s)")
    }

    init {
        step("start screen", 2f, { on<StartScreen>(it) }) {}
        shot("start")
        step("tap to start") { click<StartOnClick>(current(it)!!) }

        step("saves screen", 1.5f, { on<SavesSelectionScreen>(it) }) {
            val screen = current(it) as SavesSelectionScreen
            if (screen.numberOfSaves == 0) {
                screen.addSave(GameSave(creationDate = Date(), lastAccessedDate = Date()).also { save -> save.name = "Test" })
            }
        }
        shot("saves")
        step("select save", 1f) { click<SelectOrLoadSave>(current(it)!!) }
        step("load save", 1f) { if (on<SavesSelectionScreen>(it)) click<SelectOrLoadSave>(current(it)!!) }

        step("stage select screen", 1.5f, { on<StageSelectionScreen>(it) }) {}
        shot("stages")
        step("select stage 1", 1f) { click<SelectOrLoadStage>(current(it)!!) }
        step("load stage 1", 1f) { if (on<StageSelectionScreen>(it)) click<SelectOrLoadStage>(current(it)!!) }

        step("battle", 2f, { on<StageScreen>(it) }) {}
        shot("help")
        step("close help", 1f) { stage(it).selfTest("closeHelp") }
        shot("battle")
        step("build units", 6f) { stage(it).selfTest("build") }
        shot("building")
        step("build more", 15f) { stage(it).selfTest("build") }
        shot("units")
        step("unit upgrade menu", 1f) { stage(it).selfTest("unitMenu") }
        shot("unit-menu")
        step("close unit menu", 1f) { stage(it).selfTest("hideMenus") }
        step("special attack slots", 1f) { stage(it).selfTest("specialSide") }
        shot("special-slots")
        step("special attack menu", 1f) { stage(it).selfTest("specialMenu") }
        shot("special-menu")
        step("close special menu", 1f) { stage(it).selfTest("hideMenus") }
        step("formation slots", 1f) { stage(it).selfTest("formationSide") }
        shot("formation-slots")
        step("build slots again", 1f) { stage(it).selfTest("buildSide") }
        step("base upgrade", 1.5f) { stage(it).selfTest("baseUpgrade") }
        shot("base-upgrade")
        step("close base upgrade", 1.5f) { stage(it).selfTest("baseUpgrade") }
        step("system menu", 1f) { stage(it).selfTest("systemMenu") }
        shot("system-menu")
        step("close system menu", 1f) { stage(it).selfTest("hideMenus") }
        step("destroy the enemy base", 4f) { stage(it).selfTest("win") }
        shot("result")
        step("save and continue", 4f) {
            click<SaveAndExitStage>(current(it)!!)
            this.dumpSaves("right after Save & Continue", null)
        }

        step("back at the start screen", 2f, { on<StartScreen>(it) }) {}
        shot("start-again")
        step("tap to start again") { click<StartOnClick>(current(it)!!) }
        step("saves screen again", 1.5f, { on<SavesSelectionScreen>(it) }) {
            this.dumpSaves("on the saves screen again", current(it) as SavesSelectionScreen)
        }
        shot("saves-again")
        step("select save again", 1f) { click<SelectOrLoadSave>(current(it)!!) }
        step("load save again", 1f) { if (on<SavesSelectionScreen>(it)) click<SelectOrLoadSave>(current(it)!!) }
        step("stage select again", 1.5f, { on<StageSelectionScreen>(it) }) {}
        shot("stages-again")
        step("select stage 2", 1f) { click<SelectOrLoadStage>(current(it)!!, 1) }
        step("load stage 2", 1f) { if (on<StageSelectionScreen>(it)) click<SelectOrLoadStage>(current(it)!!, 1) }
        step("battle 2", 2f, { on<StageScreen>(it) }) {}
        step("close help 2", 1f) { stage(it).selfTest("closeHelp") }
        step("build units 2", 10f) { stage(it).selfTest("build") }
        shot("battle-2")
    }

    /** Called by [MainGame.render] after each frame is drawn. */
    fun tick(game: MainGame, delta: Float) {
        this.clock += delta
        if (this.index >= this.steps.size) {
            if (this.index == this.steps.size) {
                this.index += 1
                this.log("DONE")
                Gdx.app.exit()
                System.exit(0)
            }
            return
        }
        val step = this.steps[this.index]
        if (this.readySince < 0f) {
            if (this.clock - this.stepStart > 240f) {
                this.log("TIMEOUT waiting for: ${step.name} (screen ${current(game)?.javaClass?.simpleName})")
                System.exit(2)
            }
            if (!step.ready(game)) return
            this.readySince = this.clock
            this.log(step.name)
            step.run(game)
        }
        if (this.clock - this.readySince >= step.wait) {
            this.index += 1
            this.readySince = -1f
            this.stepStart = this.clock
        }
    }

    /** Logs a crash on the render thread before it takes the game down. */
    fun crashed(error: Throwable) {
        this.log("CRASH: " + error.stackTraceToString())
    }
}
