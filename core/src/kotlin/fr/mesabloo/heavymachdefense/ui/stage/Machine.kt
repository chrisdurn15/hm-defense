package fr.mesabloo.heavymachdefense.ui.stage

import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Image
import fr.mesabloo.heavymachdefense.data.MachineKind
import fr.mesabloo.heavymachdefense.data.models.MachineModel
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager

class Machine(val kind: MachineKind, val level: Int) : Group() {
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
