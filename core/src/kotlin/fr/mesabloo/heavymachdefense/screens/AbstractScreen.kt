package fr.mesabloo.heavymachdefense.screens

import aurelienribon.tweenengine.Timeline
import aurelienribon.tweenengine.Tween
import aurelienribon.tweenengine.TweenCallback.COMPLETE
import aurelienribon.tweenengine.TweenManager
import aurelienribon.tweenengine.equations.Quart
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.InputMultiplexer
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import fr.mesabloo.heavymachdefense.MainGame
import fr.mesabloo.heavymachdefense.ifDebug
import fr.mesabloo.heavymachdefense.tweens.ActorAccessor
import fr.mesabloo.heavymachdefense.tweens.ActorAccessor.Companion.POSITION
import fr.mesabloo.heavymachdefense.tweens.ActorAccessor.Companion.SCALE
import fr.mesabloo.heavymachdefense.ui.debug.DebugInfo
import fr.mesabloo.heavymachdefense.ui.loading.*
import fr.mesabloo.heavymachdefense.world.UIWorld
import fr.mesabloo.heavymachdefense.world.UI_HEIGHT
import fr.mesabloo.heavymachdefense.world.UI_WIDTH
import ktx.app.KtxScreen
import kotlin.properties.Delegates

abstract class AbstractScreen(val game: MainGame, isLoading: Boolean = false) : KtxScreen {
    val ui = UIWorld()
    val background = Group()
    private val foreground = Group()

    private lateinit var debugInfo: DebugInfo

    init {
        this.ui.addActor(this.background)
        this.ui.addActor(this.foreground)

        ifDebug {
            this.foreground.addActor(DebugInfo().also {
                this.debugInfo = it

                it.setPosition(0f, UI_HEIGHT - it.prefHeight)
                it.touchable = Touchable.disabled
            })
        }
    }

    private var loadingAnimationDone: Boolean by Delegates.observable(false) { _, _, new ->
        if (new && loadingDone) {
            this.game.nextScreen()
        }
    }
    private var loadingDone: Boolean by Delegates.observable(false) { _, _, new ->
        if (new && loadingAnimationDone) {
            this.game.nextScreen()
        }
    }
    private lateinit var nextScreen: MainGame.() -> Unit

    protected val mux = InputMultiplexer()

    private val tweenManager = TweenManager()

    private companion object {
        const val LOADING_DURATION = 0.65f
        const val LOADING_END_DELAY = 0.5f

        private val easeEquation = Quart.INOUT

        /**
         * The loading door, -[GameMain start] and -[GameMain tick] on a retina iPhone. The pieces are the iPad
         * images flagged for retina (half a point per pixel) and scaled: left and right by 2, top, bottom and centre
         * by 1.5. Centres in points from the bottom left of the 320 x 480 screen, here in pixels (times 2):
         * open (_startPos) top y 672, bottom y -192, left x -128, right x 448; closed (_destPos) top y 304,
         * bottom y 176, left x 96, right x 224; top and bottom at x 160, left and right at y 240. The centre
         * piece rides on the bottom piece (see DOOR_CENTER_ABOVE_BOTTOM). The animation's timing and easing are the remake's.
         */
        private class Door(val closedX: Float, val closedY: Float, val openX: Float, val openY: Float)

        const val DOOR_CENTER_X = 320f
        const val DOOR_CENTER_SCALE = 1.5f

        /**
         * The centre piece is a child of the bottom piece (-[GameMain start]: [_imgLoading+4 addChild:]) at (0, 84)
         * points, so it moves with it and its offset is scaled by the bottom piece's 1.5: 126 points (252 pixels)
         * above the bottom piece's centre. That puts it inside the top piece's ring when the door is closed.
         */
        const val DOOR_CENTER_ABOVE_BOTTOM = 84f * 1.5f * 2f
        const val DOOR_BOTTOM_CLOSED_Y = 176f * 2f
        const val DOOR_BOTTOM_OPEN_Y = -192f * 2f

        /** A piece's size on screen: its pixels at half a point each, times [scale], at 2 pixels per point. */
        private fun sizeDoorPiece(actor: Actor, scale: Float) {
            actor.setSize(actor.width * 0.5f * scale * 2f, actor.height * 0.5f * scale * 2f)
        }

        // added left, right, top, bottom, then the centre, like the original
        private fun doorPieces(): List<Pair<Actor, Door>> = listOf(
            LeftPane().also { sizeDoorPiece(it, 2f) } to Door(96f * 2f, 240f * 2f, -128f * 2f, 240f * 2f),
            RightPane().also { sizeDoorPiece(it, 2f) } to Door(224f * 2f, 240f * 2f, 448f * 2f, 240f * 2f),
            TopPane().also { sizeDoorPiece(it, 1.5f) } to Door(160f * 2f, 304f * 2f, 160f * 2f, 672f * 2f),
            BottomPane().also { sizeDoorPiece(it, 1.5f) } to Door(160f * 2f, DOOR_BOTTOM_CLOSED_Y, 160f * 2f, DOOR_BOTTOM_OPEN_Y),
        )
    }

    var isLoading: Boolean = isLoading
        private set

    init {
        Tween.registerAccessor(Actor::class.java, ActorAccessor())
    }

    override fun hide() {
        Gdx.app.debug(this.javaClass.simpleName, "Hiding application")
    }

    override fun show() {
        Gdx.app.debug(this.javaClass.simpleName, "Showing application")

        if (this.isLoading)
            return

        this.mux.addProcessor(this.ui)
    }

    override fun pause() {
        Gdx.app.debug(this.javaClass.simpleName, "Pausing application")

        Gdx.input.inputProcessor = null
    }

    override fun resume() {
        Gdx.app.debug(this.javaClass.simpleName, "Resuming application")

        Gdx.input.inputProcessor = this.mux
    }

    override fun dispose() {
        Gdx.app.debug(this.javaClass.simpleName, "Disposing screen")

        super.dispose()

        this.ui.dispose()
    }

    override fun resize(width: Int, height: Int) {
        super.resize(width, height)

        this.ui.resize(width, height)
    }

    override fun render(delta: Float) {
        super.render(delta)

        ifDebug {
            this.debugInfo.zIndex = 5000000
        }

        this.ui.act(delta)
        this.tweenManager.update(delta)
        this.ui.draw()
    }

    fun addLoadingOverlay(finishedLoading: () -> Boolean, switchScreen: MainGame.() -> Unit) {
        this.isLoading = true

        this.nextScreen = switchScreen

        Tween.call { _, source ->
            if (finishedLoading()) {
                this.loadingDone = true
                source.kill()
            }
        }
            .repeat(-1, 0.1f)
            .start(this.tweenManager)

        val tweens = mutableListOf<Tween>()

        // -[GameMain start] / -[GameMain tick] on iPhone: the door pieces close from _startPos to _destPos
        for ((piece, door) in doorPieces()) {
            this.foreground.addActor(piece.also {
                it.setPosition(door.openX - it.width / 2f, door.openY - it.height / 2f)
                tweens.add(
                    Tween.to(it, POSITION, LOADING_DURATION)
                        .target(door.closedX - it.width / 2f, door.closedY - it.height / 2f)
                        .ease(easeEquation)
                )
            })
        }
        this.foreground.addActor(CenterDot().also {
            sizeDoorPiece(it, DOOR_CENTER_SCALE)
            it.setPosition(DOOR_CENTER_X - it.width / 2f, DOOR_BOTTOM_OPEN_Y + DOOR_CENTER_ABOVE_BOTTOM - it.height / 2f)

            // it moves with the bottom piece (same tween)
            tweens.add(
                Tween.to(it, POSITION, LOADING_DURATION)
                    .target(DOOR_CENTER_X - it.width / 2f, DOOR_BOTTOM_CLOSED_Y + DOOR_CENTER_ABOVE_BOTTOM - it.height / 2f)
                    .ease(easeEquation)
            )
        })

        tweens.fold(Timeline.createParallel()) { timeline, tween -> timeline.push(tween) }
            .setCallbackTriggers(COMPLETE)
            .setCallback { _, _ -> this.loadingAnimationDone = true }
            .start(this.tweenManager)
    }

    fun addLoadingOverlayEnd() {
        this.isLoading = true

        val tweens = mutableListOf<Tween>()

        for ((piece, door) in doorPieces()) {
            this.foreground.addActor(piece.also {
                it.setPosition(door.closedX - it.width / 2f, door.closedY - it.height / 2f)
                tweens.add(
                    Tween.to(it, POSITION, LOADING_DURATION)
                        .target(door.openX - it.width / 2f, door.openY - it.height / 2f)
                        .ease(easeEquation)
                        .delay(LOADING_END_DELAY)
                )
            })
        }
        this.foreground.addActor(CenterDot().also {
            sizeDoorPiece(it, DOOR_CENTER_SCALE)
            it.setPosition(DOOR_CENTER_X - it.width / 2f, DOOR_BOTTOM_CLOSED_Y + DOOR_CENTER_ABOVE_BOTTOM - it.height / 2f)

            // the next screen is shown after 0.25 s (the remake's timing; the lid itself does not change)
            tweens.add(Tween.to(it, SCALE, 0.25f)
                .target(1f, 1f)
                .ease(easeEquation)
                .setCallbackTriggers(COMPLETE)
                .setCallback { _, _ ->
                    this.isLoading = false
                    this.show()
                })
            tweens.add(
                Tween.to(it, POSITION, LOADING_DURATION)
                    .target(DOOR_CENTER_X - it.width / 2f, DOOR_BOTTOM_OPEN_Y + DOOR_CENTER_ABOVE_BOTTOM - it.height / 2f)
                    .ease(easeEquation)
                    .delay(LOADING_END_DELAY)
            )
        })

        tweens.fold(Timeline.createParallel()) { timeline, tween -> timeline.push(tween) }
            .setCallbackTriggers(COMPLETE)
            .setCallback { _, _ -> this@AbstractScreen.removeLoadingOverlayEnd() }
            .start(this.tweenManager)
    }

    fun removeLoadingOverlayEnd() {
        Gdx.app.debug(this.javaClass.simpleName, "Removing loading screen actors")

        this.foreground.children
            .filter { it is BottomPane || it is CenterDot || it is LeftPane || it is RightPane || it is TopPane }
            .forEach { it.remove() }

        Gdx.input.inputProcessor = this.mux
    }
}