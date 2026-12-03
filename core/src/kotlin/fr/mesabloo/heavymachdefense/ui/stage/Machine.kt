package fr.mesabloo.heavymachdefense.ui.stage

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Image
import fr.mesabloo.heavymachdefense.data.MachineKind
import fr.mesabloo.heavymachdefense.data.models.MachineModel
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

class Machine(val kind: MachineKind, val level: Int) : Group() {
    private companion object {
        /** How much bigger (as a fraction of its size) a machine gets at the top of a bounce. */
        const val BOUNCE_AMOUNT = 0.05f

        /** Number of bounces per second while moving. */
        const val BOUNCES_PER_SECOND = 2.5f
    }

    /**
     * Whether the machine is currently driving. Moving machines bounce slightly, which also looks like
     * they get a little closer to the camera, since the battlefield is seen from above.
     */
    var moving: Boolean = false

    // start at a random point of the bounce so that machines built together do not bounce in sync
    private var bounceTime = Random.nextFloat()
    private var wasMoving = false

    override fun act(delta: Float) {
        if (this.moving) {
            this.bounceTime += delta
            val bounce = 1f + BOUNCE_AMOUNT * abs(sin(this.bounceTime * BOUNCES_PER_SECOND * PI.toFloat()))
            this.setScale(bounce)
            this.wasMoving = true
        } else if (this.wasMoving) {
            // settle back to normal size once the machine stops
            this.setScale(1f)
            this.wasMoving = false
        }

        super.act(delta)
    }

    init {
        val oLevel = level.toString().padStart(2, '0')

        val model = MachineModel(kind.machineName, level)

        val body =
            Image(stageAssetsManager.unsafeRegion(StageAssetsManager.MACHINE_BODIES, "${kind.machineName}-$oLevel"))

        // TODO: feet

        this.addActor(body.also {
            this.width = it.width
            this.height = it.height

            it.setPosition(0f, 0f)
        })

        // Some machines (the tanker) have no weapon sprites at all.
        val weaponRegion =
            stageAssetsManager.regionOrNull(StageAssetsManager.MACHINE_WEAPONS, "${kind.machineName}-$oLevel")

        if (weaponRegion != null) {
            val weapon1 = Image(weaponRegion)
            val weapon2 = Image(TextureRegion(weaponRegion).also { it.flip(false, true) })

            this.addActor(weapon1.also {
                it.setPosition(
                    body.width / 2f + model.leftWeaponOffset.first - it.width / 2f,
                    body.height / 2f + model.leftWeaponOffset.second - it.height / 2f
                )
                it.zIndex = 5000
            })
            this.addActor(weapon2.also {
                it.setPosition(
                    body.width / 2f + model.rightWeaponOffset.first - it.width / 2f,
                    body.height / 2f + model.rightWeaponOffset.second - it.height / 2f
                )
                it.zIndex = 5000
            })
        }
    }
}
