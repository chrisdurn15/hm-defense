package fr.mesabloo.heavymachdefense.world

import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.utils.viewport.FitViewport
import fr.mesabloo.heavymachdefense.DEBUG
import fr.mesabloo.heavymachdefense.internal.Batcher

/*
 * The screen, in pixels of a retina iPhone: the original's iPhone layout is 320 x 480 points, drawn at 2 pixels
 * per point (-[EAGLView initWithCoder:] sets a content scale of 2). The original's art is mostly flagged for
 * retina, so one image pixel is one of these units, exactly as the remake draws it.
 * (The iPad layout was 768 x 1024; see fr.mesabloo.heavymachdefense.orig.ODevice.)
 */
const val UI_WIDTH = 640f
const val UI_HEIGHT = 960f

class UIWorld : Stage(FitViewport(UI_WIDTH, UI_HEIGHT)) {
    private val camera: OrthographicCamera = OrthographicCamera(UI_WIDTH, UI_HEIGHT)

    private val batch = Batcher()

    init {
        this.viewport.camera = this.camera

        this.camera.position.set(UI_WIDTH / 2, UI_HEIGHT / 2, 0f)
        this.camera.update()

        if (DEBUG) this.isDebugAll = true
    }

    fun resize(width: Int, height: Int) {
        this.viewport.update(width, height, true)
    }

    override fun draw() {
        super.draw()

        this.camera.update()
        this.batch.projectionMatrix = this.camera.combined

        this.batch.flush()
    }

    override fun dispose() {
        super.dispose()

        this.batch.dispose()
    }
}