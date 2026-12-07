package fr.mesabloo.heavymachdefense.ui.stage

import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import kotlin.properties.Delegates
import kotlin.reflect.KProperty0

class HpGaugesBackground : Image(stageAssetsManager.get(StageAssetsManager.UI.HP_GAUGE)) {
    init {
        this.touchable = Touchable.disabled
    }
}

class PlayerGauge(private val life: KProperty0<Long>) :
    Image(stageAssetsManager.get(StageAssetsManager.UI.PLAYER_HP_GAUGE)) {
    private val baseLife = life.get()
    private var assigned = false
    private var baseWidth by Delegates.vetoable(0f) { _, _, _ -> !this.assigned }

    override fun act(delta: Float) {
        super.act(delta)

        this.baseWidth = this.width
        this.assigned = true

        val newLife = this.life.get()
        val percentOfLifeLost = newLife.toFloat() / baseLife.toFloat()

        this.width = this.baseWidth * percentOfLifeLost
    }
}

class EnemyGauge(private val life: KProperty0<Long>) :
    Image(stageAssetsManager.get(StageAssetsManager.UI.ENEMY_HP_GAUGE)) {
    private val baseLife = life.get()
    private var assigned = false
    private var assigned2 = false
    private var baseWidth by Delegates.vetoable(0f) { _, _, _ -> !this.assigned }
    private var baseX by Delegates.vetoable(0f) { _, _, _ -> !this.assigned2 }

    override fun act(delta: Float) {
        super.act(delta)

        this.baseWidth = this.width
        this.assigned = true
        this.baseX = this.x
        this.assigned2 = true

        val newLife = this.life.get()
        val percentOfLifeLost = newLife.toFloat() / baseLife.toFloat()

        this.width = this.baseWidth * percentOfLifeLost
        this.x = this.baseX + this.baseWidth - this.baseWidth * percentOfLifeLost
    }
}

/**
 * The two HP gauges (GameUI_HpGauge, split in a player half and an enemy half). On iPhone the original places
 * the halves 12 pixels further apart than on iPad (-[GuiGame init]: (-102, 231) and (32, 231) points from the
 * screen centre), so the enemy half is drawn [gap] pixels to the right of where it touches the player half.
 */
class HpGauges(playerLife: KProperty0<Long>, enemyLife: KProperty0<Long>, gap: Float = 0f) : Group() {
    init {
        val region: com.badlogic.gdx.graphics.g2d.TextureRegion = stageAssetsManager.get(StageAssetsManager.UI.HP_GAUGE)
        val half = region.regionWidth / 2
        this.addActor(Image(com.badlogic.gdx.graphics.g2d.TextureRegion(region, 0, 0, half, region.regionHeight)))
        this.addActor(Image(com.badlogic.gdx.graphics.g2d.TextureRegion(region, half, 0, half, region.regionHeight)).also {
            it.x = half + gap
        })
        this.width = region.regionWidth + gap
        this.height = region.regionHeight.toFloat()
        this.addActor(PlayerGauge(playerLife).also {
            it.setPosition(76f, 13f)
        })
        this.addActor(EnemyGauge(enemyLife).also {
            it.setPosition(272f + gap, 13f)
        })
        this.touchable = com.badlogic.gdx.scenes.scene2d.Touchable.disabled
    }
}
