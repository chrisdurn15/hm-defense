package fr.mesabloo.heavymachdefense.ui.stage.slots

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import fr.mesabloo.heavymachdefense.data.*
import fr.mesabloo.heavymachdefense.entities.buildMachineTemplate
import fr.mesabloo.heavymachdefense.managers.FontManager
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import fr.mesabloo.heavymachdefense.managers.fontManager
import fr.mesabloo.heavymachdefense.orig.OMachModelActor
import fr.mesabloo.heavymachdefense.orig.machinePicture
import fr.mesabloo.heavymachdefense.orig.origData
import fr.mesabloo.heavymachdefense.ui.stage.BuildQueue
import kotlin.reflect.KProperty0

abstract class BuildSlot(
    protected val cellCounter: KProperty0<Long>,
    internal val queue: BuildQueue,
    private val max: Int
) : Group() {
    var isDisabled: Boolean = false

    private val cover = Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_SLOT_COVER))

    var cellCost: Int = 0
        protected set

    protected var building: Int = 0
    private val buildIndicators =
        List(this.max) { Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_SLOT_INDICATOR_BLUE)) }

    init {
        this.addActor(Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_SLOT_BACKGROUND)).also {
            this.width = it.width
            this.height = it.height

            it.setPosition(0f, 0f)
        })

        this.addActor(Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_SLOT_FOREGROUND)).also {
            it.setPosition(-51f, -50f)

            it.touchable = Touchable.enabled
        })

        this.buildIndicators.forEachIndexed { index, image ->
            this.addActor(image.also {
                it.setPosition(-16f, 12f - index * 12f)
            })
        }

        this.addActor(this.cover)
        this.cover.setPosition(-51f, -50f)
    }

    override fun act(delta: Float) {
        updateBuildingNumber()

        this.isDisabled = this.cellCounter.get() < this.cellCost || this.building >= this.max
        this.cover.zIndex = if (this.isDisabled) 50000000 else 0

        for (index in 0 until max) {
            val image = this.buildIndicators[index]

            image.drawable = TextureRegionDrawable(
                stageAssetsManager.get(
                    if (index < building) {
                        StageAssetsManager.UI.BUILD_SLOT_INDICATOR_RED
                    } else {
                        StageAssetsManager.UI.BUILD_SLOT_INDICATOR_BLUE
                    }
                )
            )
        }

        super.act(delta)
    }

    protected abstract fun updateBuildingNumber()
}

class MachineBuildSlot(
    private val slot: MachineSlot,
    private val save: GameSave,
    private val builds: Builds,
    cellCounter: KProperty0<Long>,
    queue: BuildQueue
) : BuildSlot(cellCounter, queue, builds.machines[slot.kind to save.machineUpgrades[slot.kind]!!]!!.maxAllowed) {
    var level: Int = (save.machineUpgrades[slot.kind] ?: 1).coerceIn(1..10)
        set(value) {
            field = value.coerceIn(1..10)
            updateSlot()
        }
    val kind: MachineKind = slot.kind

    private var machine: Actor
    private val cell: Actor

    init {
        this.machine = machinePicture(this.slot.kind, this.level, 60f) ?: Group()

        this.addActor(Label(slot.kind.machineName, Label.LabelStyle().also {
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_11_WHITE]
            it.fontColor = Color.WHITE
        }).also {
            it.setPosition(33f - it.prefWidth / 2f, -17f)

            it.touchable = Touchable.disabled
        })

        this.addActor(Label(this.cellCost.toString(), Label.LabelStyle().also {
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_12_WHITE]
            it.fontColor = Color.WHITE
        }).also {
            this.cell = it
        })

        this.updateSlot()
    }

    private fun updateSlot() {
        if (this.machine.hasParent()) {
            this.machine.remove()

            this.machine = machinePicture(this.slot.kind, this.level, 60f) ?: Group()
        }

        this.addActor(this.machine)

        this.cellCost = builds.machines[Pair(this.slot.kind, level)]?.cellCost ?: 9999

        // centred on the 64 x 64 slot background
        this.machine.setPosition(32f - this.machine.width / 2f, 32f - this.machine.height / 2f)
        this.machine.touchable = Touchable.disabled

        (this.cell as Label).setText(this.cellCost.toString())
        (this.cell as Label).pack()
        this.cell.setPosition(-28f - this.cell.width / 2f, 51f)
        this.cell.touchable = Touchable.disabled
    }

    override fun updateBuildingNumber() {
        this.building = super.queue.getNumberOf(this.kind)
    }
}

/**
 * A turret's build slot: its picture is the original's turret (MachBuild_Name's Turret column), and building
 * it asks for the spot to build it on (-[DlgBuildMach buildMach:]).
 */
class TurretBuildSlot(
    slot: TurretSlot,
    save: GameSave,
    private val builds: Builds,
    cellCounter: KProperty0<Long>,
    queue: BuildQueue
) :
    BuildSlot(cellCounter, queue, builds.turrets[slot.kind to (save.turretUpgrades[slot.kind] ?: 1)]?.maxAllowed ?: 1) {
    val kind: TurretKind = slot.kind
    var level: Int = (save.turretUpgrades[slot.kind] ?: 1).coerceIn(1..5)
        set(value) {
            field = value.coerceIn(1..5)
            this.updateSlot()
        }

    private var picture: Actor? = null
    private val cell: Label

    init {
        this.addActor(Label(slot.kind.turretName, Label.LabelStyle().also {
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_11_WHITE]
            it.fontColor = Color.WHITE
        }).also {
            it.setPosition(33f - it.prefWidth / 2f, -17f)
            it.touchable = Touchable.disabled
        })
        this.cell = Label("", Label.LabelStyle().also {
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_12_WHITE]
            it.fontColor = Color.WHITE
        })
        this.addActor(this.cell)
        this.updateSlot()
    }

    private fun updateSlot() {
        this.picture?.remove()
        val name = origData.machBuildName.firstOrNull {
            it["MachName"]?.trim() == "%s_%02d".format(TURRET_ROW_NAMES[this.kind], this.level)
        }?.get("Turret")?.trim()
        this.picture = name?.let { OMachModelActor.fromName(it, 60f) }?.also {
            it.setPosition(32f - it.width / 2f, 32f - it.height / 2f)
            this.addActor(it)
        }
        this.cellCost = this.builds.turrets[this.kind to this.level]?.cellCost ?: 9999
        this.cell.setText(this.cellCost.toString())
        // the label was made empty: size it to its text, or it sits lower than the machines' cost labels
        this.cell.pack()
        this.cell.setPosition(-28f - this.cell.width / 2f, 51f)
        this.cell.touchable = Touchable.disabled
    }

    override fun updateBuildingNumber() {
        this.building = super.queue.getNumberOf(this.kind)
    }

    companion object {
        val TURRET_ROW_NAMES = mapOf(
            TurretKind.RIFLE to "RifleTurret",
            TurretKind.MISSILE to "MissileTurret",
            TurretKind.VULCAN to "Vulcan",
            TurretKind.PLASMA to "PlasmaCannon",
            TurretKind.ION to "IonCannon",
            TurretKind.LASER to "LaserTurret",
        )
    }
}

class SpecialBuildSlot(
    private val slot: SpecialSlot,
    private val save: GameSave,
    private val specials: Specials
) : Group() {
    private val counter: Label
    private lateinit var icon: Image
    private var shownLevel = 0

    val kind: SpecialKind get() = this.slot.kind

    var isDisabled: Boolean = false

    private val cover = Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_SLOT_COVER))

    private val cell: Actor

    init {
        val maxLevel = combatData.specialMaxLevel(this.slot.kind)
        val level = this.save.specialUpgrades[this.slot.kind]?.coerceIn(1..maxLevel) ?: 1
        this.shownLevel = level

        this.addActor(Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_SLOT_BACKGROUND)).also {
            this.width = it.width
            this.height = it.height

            it.setPosition(0f, 0f)
        })

        this.addActor(Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_SLOT_FOREGROUND)).also {
            it.setPosition(-51f, -50f)

            it.touchable = Touchable.enabled
        })

        this.addActor(
            Image(
                stageAssetsManager.unsafeRegion(
                    StageAssetsManager.UI.SPECIAL_ICONS,
                    "${this.slot.kind.iconTilePrefix}$level"
                )
            ).also {
                this.icon = it
                it.setPosition(0f, 0f)

                it.touchable = Touchable.enabled
            })

        this.addActor(Label("${this.save.specialCount[this.slot.kind]}", Label.LabelStyle().also {
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_11_WHITE]
            it.fontColor = Color.WHITE
        }).also {
            this.counter = it

            it.setPosition(33f - it.prefWidth / 2f, -17f)
        })

        this.addActor(this.cover)
        this.cover.setPosition(-51f, -50f)

        this.addActor(Label("$level/$maxLevel", Label.LabelStyle().also {
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_12_WHITE]
            it.fontColor = Color.WHITE
        }).also {
            this.cell = it
        })

        this.updateSlot()
    }

    private fun updateSlot() {
        val maxLevel = combatData.specialMaxLevel(this.slot.kind)
        val level = this.save.specialUpgrades[this.slot.kind]?.coerceIn(1..maxLevel) ?: 1

        // show the uses left, and the icon of the current level
        this.counter.setText("${this.save.specialCount[this.slot.kind] ?: 0}")
        if (level != this.shownLevel) {
            this.shownLevel = level
            stageAssetsManager.regionOrNull(StageAssetsManager.UI.SPECIAL_ICONS, "${this.slot.kind.iconTilePrefix}$level")
                ?.let { (this.icon.drawable as TextureRegionDrawable).region = it }
        }

        (this.cell as Label).setText("$level/$maxLevel")
        this.cell.setPosition(-28f - this.cell.width / 2f, 51f)
        this.cell.touchable = Touchable.disabled
    }

    override fun act(delta: Float) {
        this.updateSlot()

        this.isDisabled = this.counter.textEquals("0")
        this.cover.zIndex = if (this.isDisabled) 50000000 else 0

        super.act(delta)
    }
}