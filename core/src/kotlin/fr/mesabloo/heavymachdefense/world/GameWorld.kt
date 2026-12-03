package fr.mesabloo.heavymachdefense.world

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.physics.box2d.*
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.utils.Array
import com.badlogic.gdx.utils.Disposable
import fr.mesabloo.heavymachdefense.BG_BORDER
import fr.mesabloo.heavymachdefense.PPM
import fr.mesabloo.heavymachdefense.data.MachineKind
import fr.mesabloo.heavymachdefense.ifDebug
import fr.mesabloo.heavymachdefense.ui.stage.Machine
import fr.mesabloo.heavymachdefense.ui.stage.Terrain
import ktx.actors.contains
import ktx.box2d.body
import ktx.box2d.box
import ktx.box2d.createWorld

class GameWorld(private val terrain: Terrain) : Disposable {
    private companion object {
        // The terrain is 512 x 2048 pixels: the ally base sits at the bottom, the enemy base at the top.

        /** Height (in pixels) at which new machines appear, just in front of the ally base. */
        const val MACHINE_SPAWN_Y = 168f

        /** Height (in pixels) at which machines stop, just in front of the enemy base. */
        const val MACHINE_STOP_Y = 1896f

        /** Horizontal offsets (in pixels, from the middle of the terrain) cycled through for successive spawns. */
        val MACHINE_SPAWN_LANES = floatArrayOf(0f, -48f, 48f, -96f, 96f)

        /**
         * PLACEHOLDER: how fast machines move, in pixels per second.
         * The real per-machine speeds are not known yet; replace this once they are extracted from the original game.
         */
        const val PLACEHOLDER_MACHINE_SPEED = 40f
    }

    val world: World = createWorld()

    private val debugRenderer = Box2DDebugRenderer()

    private val bodies = Array<Body>(50)

    private val machines = mutableListOf<Body>()
    private var nextSpawnLane = 0

    /**
     * Places a new allied machine in front of the ally base, and sends it towards the enemy base.
     */
    fun spawnMachine(kind: MachineKind, level: Int) {
        val actor = Machine(kind, level).also {
            // machine sprites face right, so turn them to face the enemy base at the top
            it.setOrigin(it.width / 2f, it.height / 2f)
            it.rotation = 90f
            it.moving = true
        }

        val x = 512f / 2f + MACHINE_SPAWN_LANES[this.nextSpawnLane]
        this.nextSpawnLane = (this.nextSpawnLane + 1) % MACHINE_SPAWN_LANES.size

        val body = this.world.body {
            type = BodyDef.BodyType.KinematicBody
            box(width = actor.width / PPM, height = actor.height / PPM) {
                isSensor = true
            }
            userData = actor

            position.set(x / PPM, MACHINE_SPAWN_Y / PPM)
        }
        body.setLinearVelocity(0f, PLACEHOLDER_MACHINE_SPEED / PPM)

        this.machines.add(body)

        Gdx.app.debug(this.javaClass.simpleName, "Spawned ${kind.machineName} level $level")
    }

    init {
        this.world.setContactListener(object : ContactListener {
            override fun beginContact(p0: Contact) {
                val bodyA = p0.fixtureA
                val bodyB = p0.fixtureB

                if ((bodyA.userData == BG_BORDER && !bodyB.isSensor) || (bodyB.userData == BG_BORDER && !bodyA.isSensor)) {
                    Gdx.app.debug(this.javaClass.simpleName, "Contact with border detected")
                }
            }

            override fun endContact(p0: Contact?) {

            }

            override fun preSolve(p0: Contact?, p1: Manifold?) {

            }

            override fun postSolve(p0: Contact?, p1: ContactImpulse?) {

            }
        })
    }

    fun render(deltaTime: Float) {
        this.world.step(1 / 60f, 6, 2)

        // stop machines once they reach the enemy base (no combat yet)
        this.machines.forEach { body ->
            if (body.position.y * PPM >= MACHINE_STOP_Y && body.linearVelocity.y > 0f) {
                body.setLinearVelocity(0f, 0f)
                (body.userData as? Machine)?.moving = false
            }
        }

        bodies.clear()
        this.world.getBodies(bodies)

        bodies.forEach { body ->
            val pos = body.position
            (body.userData as? Actor)?.also {
                it.setPosition(pos.x * PPM - it.width / 2f, pos.y * PPM - it.height / 2f)

                if (!this.terrain.contains(it)) {
                    this.terrain.addActor(it)
                }
            }
        }

        ifDebug {
            this.debugRenderer.render(this.world, this.terrain.stage.camera.combined.cpy().translate(128f, 180f, 0f))
        }
    }

    override fun dispose() {
        this.world.dispose()
    }
}