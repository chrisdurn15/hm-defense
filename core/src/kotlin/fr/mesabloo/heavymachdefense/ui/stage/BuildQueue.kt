package fr.mesabloo.heavymachdefense.ui.stage

import aurelienribon.tweenengine.Tween
import aurelienribon.tweenengine.TweenManager
import aurelienribon.tweenengine.equations.Expo
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.utils.Queue
import fr.mesabloo.heavymachdefense.data.*
import fr.mesabloo.heavymachdefense.managers.FontManager
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import fr.mesabloo.heavymachdefense.managers.fontManager
import fr.mesabloo.heavymachdefense.orig.OMachModelActor
import fr.mesabloo.heavymachdefense.orig.machinePicture
import fr.mesabloo.heavymachdefense.orig.origData
import fr.mesabloo.heavymachdefense.ui.stage.slots.TurretBuildSlot
import fr.mesabloo.heavymachdefense.timers.cellMiningTimer
import fr.mesabloo.heavymachdefense.tweens.ActorAccessor
import fr.mesabloo.heavymachdefense.tweens.ActorAccessor.Companion.POSITION
import kotlin.reflect.KMutableProperty0

abstract class BuildItem(internal var elapsed: Float, internal var timeToBuild: Float)
class BuildMachineItem(val kind: MachineKind, val level: Int, builds: Builds) :
    BuildItem(0f, builds.machines[kind to level]!!.time)

class BuildTurretItem(val kind: TurretKind, val level: Int, builds: Builds) :
    BuildItem(0f, builds.turrets[kind to level]!!.time) {
    /** Where the turret goes, in the original's world coordinates. */
    var x = 0f
    var y = 0f
}

private class BuildItemActor(val item: BuildItem) : Group() {
    private companion object {
        const val PADDING = 2f

        /** Largest size (in pixels) a machine picture may take inside a queue slot. */
        const val MACHINE_MAX_SIZE = 48f
    }

    val gauge: Actor

    init {
        this.width = 64f
        this.height = 64f

        this.addActor(Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_QUEUE_ITEM_BACKGROUND)).also {
            it.width = this.width * 2f
            it.height = this.height * 2f
            it.setPosition(-32f, -32f)
        })

        when (val item = this.item) {
            is BuildMachineItem -> machinePicture(item.kind, item.level, MACHINE_MAX_SIZE)?.let { picture ->
                this.addActor(picture.also { it.setPosition(32f - it.width / 2f, 32f - it.height / 2f) })
            }
            is BuildTurretItem -> origData.machBuildName.firstOrNull {
                it["MachName"]?.trim() == "%s_%02d".format(TurretBuildSlot.TURRET_ROW_NAMES[item.kind], item.level)
            }?.get("Turret")?.trim()?.let { name ->
                this.addActor(OMachModelActor.fromName(name, MACHINE_MAX_SIZE).also {
                    it.setPosition(32f - it.width / 2f, 32f - it.height / 2f)
                })
            }
        }

        this.addActor(Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_QUEUE_GAUGE)).also {
            this.gauge = it

            it.setPosition(0f, PADDING)
            it.width = 0f
        })
    }

    override fun act(delta: Float) {
        this.gauge.width = (this.width - PADDING) * (this.item.elapsed / this.item.timeToBuild)

        super.act(delta)
    }
}

class BuildQueue(
    private val upgradeMenuShown: KMutableProperty0<Boolean>,
    private val upgrades: Upgrades,
    private val save: GameSave,
) : Group() {
    private companion object {
        const val SLOT_HEIGHT = 64f
        const val SLOT_PADDING = 8f
    }

    private val queue = Queue<BuildItemActor>(7)

    /**
     * Called with each item whose build time has fully elapsed, so that it can be placed on the battlefield.
     */
    var onItemBuilt: ((BuildItem) -> Unit)? = null

    private val tweenManager = TweenManager()

    init {
        Tween.registerAccessor(Actor::class.java, ActorAccessor())
    }

    fun getNumberOf(kind: MachineKind) =
        this.queue.filter { it.item is BuildMachineItem }
            .count { (it.item as BuildMachineItem).kind == kind }

    fun getNumberOf(kind: TurretKind) =
        this.queue.filter { it.item is BuildTurretItem }
            .count { (it.item as BuildTurretItem).kind == kind }

    fun build(item: BuildItem) {
        val actor = BuildItemActor(item)
        actor.item.timeToBuild *= this.upgrades.build_time[this.save.mainUpgrades[UpgradeKind.BUILD_TIME]?.minus(1) ?: 0].multiplier
        val slotsOccupied = this.queue.size

        if (slotsOccupied > 7) {
            actor.setPosition(2f, -(slotsOccupied.toFloat() - 7f) * (SLOT_HEIGHT + SLOT_PADDING))
        } else {
            actor.setPosition(2f, -SLOT_HEIGHT - SLOT_PADDING)
        }

        this.queue.addLast(actor)

        this.addActor(actor)

        Tween.to(actor, POSITION, 0.5f)
            .ease(Expo.OUT)
            .target(2f, this.height - (slotsOccupied.toFloat() + 1) * (SLOT_HEIGHT + SLOT_PADDING))
            .start(this.tweenManager)
    }

    override fun act(delta: Float) {
        if (!cellMiningTimer.isPaused && !cellMiningTimer.isStopped) {
            this.tweenManager.update(delta)

            var index = 0
            while (index < this.queue.size) {
                val item = this.queue[index]

                if (item.item.elapsed >= item.item.timeToBuild) {
                    if (this.queue.size > index) {
                        // in case there are more entries in the queue than the one we are removing
                        // move every other entry up by one item
                        for (index2 in (index + 1) until this.queue.size) {
                            val item2 = this.queue[index2]

                            if (this.tweenManager.containsTarget(item2, POSITION)) {
                                // if the item is already playing an animation, kill it
                                this.tweenManager.killTarget(item2, POSITION)
                            }

                            Tween.to(item2, POSITION, 0.5f)
                                .ease(Expo.OUT)
                                .target(2f, this.height - index2 * (SLOT_HEIGHT + SLOT_PADDING))
                                .start(this.tweenManager)
                        }
                    }

                    this.queue.removeIndex(index)
                    this.tweenManager.killTarget(item, POSITION)
                    item.remove()

                    this.onItemBuilt?.invoke(item.item)
                } else {
                    index += 1
                }

                item.item.elapsed += delta
            }

            super.act(delta)
        }
    }
}