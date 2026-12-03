package fr.mesabloo.heavymachdefense.ui.stage

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Image
import fr.mesabloo.heavymachdefense.data.MachineKind
import fr.mesabloo.heavymachdefense.data.combatData
import fr.mesabloo.heavymachdefense.data.models.MachineModel
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager

/**
 * The picture of a machine: feet (for walking machines), body and two weapons.
 *
 * Machine sprites face right (+x), so "left" is +y. The battle turns the whole group to face where the
 * machine goes, and calls [setWalkPose] every frame while it walks.
 */
class Machine(val kind: MachineKind, val level: Int) : Group() {
    private companion object {
        // From the original game's walk code (-[GobHvMach processMove_Bipod]):
        /** The body gets up to 4% bigger in the middle of a step. */
        const val BODY_BOUNCE = 0.04f

        /** The foot being moved gets up to 20% bigger in the middle of a step, as if lifted. */
        const val FOOT_LIFT = 0.20f

        // Not known yet (the original keeps it in MachInfo.mcb, not decoded yet):
        /** How far from the middle of the body the feet are, as a fraction of the body's width. */
        const val FEET_SPREAD = 0.25f
    }

    private val body: Image
    private val weapons = mutableListOf<Actor>()
    private val weaponBaseY = mutableListOf<Float>()
    private var leftFoot: Image? = null
    private var rightFoot: Image? = null

    private val centerX: Float
    private val centerY: Float
    private val footSideOffset: Float

    init {
        val oLevel = level.toString().padStart(2, '0')

        val model = MachineModel(kind.machineName, level)
        val stats = combatData.machine(kind, level)

        this.body =
            Image(stageAssetsManager.unsafeRegion(StageAssetsManager.MACHINE_BODIES, "${kind.machineName}-$oLevel"))

        this.width = this.body.width
        this.height = this.body.height
        this.centerX = this.width / 2f
        this.centerY = this.height / 2f
        this.footSideOffset = this.height * FEET_SPREAD

        // feet go below everything else
        if (stats.footSprite > 0) {
            stageAssetsManager.regionOrNull(StageAssetsManager.MACHINE_FEET, stats.footSprite.toString())?.let {
                this.leftFoot = this.addFoot(it)
                this.rightFoot = this.addFoot(it)
            }
        }

        this.addActor(this.body.also {
            it.setPosition(0f, 0f)
            it.setOrigin(this.centerX, this.centerY)
        })

        // Some machines (the tanker) have no weapon sprites at all.
        val weaponRegion =
            stageAssetsManager.regionOrNull(StageAssetsManager.MACHINE_WEAPONS, "${kind.machineName}-$oLevel")

        if (weaponRegion != null) {
            val offsets = listOf(model.leftWeaponOffset, model.rightWeaponOffset)
            val regions = listOf(weaponRegion, TextureRegion(weaponRegion).also { it.flip(false, true) })

            for ((offset, region) in offsets.zip(regions)) {
                val weapon = Image(region)
                weapon.setPosition(
                    this.centerX + offset.first - weapon.width / 2f,
                    this.centerY + offset.second - weapon.height / 2f
                )
                this.addActor(weapon)
                this.weapons.add(weapon)
                this.weaponBaseY.add(weapon.y)
            }
        }

        this.setWalkPose(0f, 0f, 0f, true, 0f)
    }

    private fun addFoot(region: TextureRegion): Image = Image(region).also {
        it.setOrigin(it.width / 2f, it.height / 2f)
        this.addActor(it)
    }

    /**
     * Places the feet and body for one frame of the walk.
     *
     * @param leftFootX forward offset of the left foot from the middle of the body, in pixels
     * @param rightFootX forward offset of the right foot
     * @param lift 0 at the start and end of a step, 1 in the middle
     * @param leftMoving whether the left foot is the one being moved
     * @param sway sideways offset of the body and weapons, in pixels
     */
    fun setWalkPose(leftFootX: Float, rightFootX: Float, lift: Float, leftMoving: Boolean, sway: Float) {
        this.leftFoot?.let {
            it.setPosition(this.centerX + leftFootX - it.width / 2f, this.centerY + this.footSideOffset - it.height / 2f)
            it.setScale(if (leftMoving) 1f + FOOT_LIFT * lift else 1f)
        }
        this.rightFoot?.let {
            it.setPosition(this.centerX + rightFootX - it.width / 2f, this.centerY - this.footSideOffset - it.height / 2f)
            it.setScale(if (leftMoving) 1f else 1f + FOOT_LIFT * lift)
        }

        this.body.setScale(1f + BODY_BOUNCE * lift)
        this.body.y = sway
        for ((weapon, baseY) in this.weapons.zip(this.weaponBaseY)) {
            weapon.y = baseY + sway
        }
    }
}
