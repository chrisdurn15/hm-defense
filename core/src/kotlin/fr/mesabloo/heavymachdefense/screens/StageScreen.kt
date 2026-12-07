package fr.mesabloo.heavymachdefense.screens

import aurelienribon.tweenengine.TweenManager
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.scenes.scene2d.ui.Label
import fr.mesabloo.heavymachdefense.managers.FontManager
import fr.mesabloo.heavymachdefense.managers.fontManager
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import fr.mesabloo.heavymachdefense.MainGame
import fr.mesabloo.heavymachdefense.data.*
import fr.mesabloo.heavymachdefense.entities.createBases
import fr.mesabloo.heavymachdefense.entities.createTerrainBody
import fr.mesabloo.heavymachdefense.data.Specials
import fr.mesabloo.heavymachdefense.listeners.stage.*
import fr.mesabloo.heavymachdefense.managers.animationManager
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import fr.mesabloo.heavymachdefense.timers.cellMiningTimer
import fr.mesabloo.heavymachdefense.ui.stage.*
import fr.mesabloo.heavymachdefense.ui.stage.buttons.*
import fr.mesabloo.heavymachdefense.ui.stage.dialog.SpecialAttackMenu
import fr.mesabloo.heavymachdefense.ui.stage.dialog.StageResult
import fr.mesabloo.heavymachdefense.ui.stage.dialog.SystemMenu
import fr.mesabloo.heavymachdefense.ui.stage.dialog.UnitUpgradeMenu
import fr.mesabloo.heavymachdefense.ui.stage.game.AllyBase
import fr.mesabloo.heavymachdefense.ui.stage.slots.MachineBuildSlot
import fr.mesabloo.heavymachdefense.ui.stage.slots.SpecialBuildSlot
import fr.mesabloo.heavymachdefense.ui.stage.slots.TurretBuildSlot
import fr.mesabloo.heavymachdefense.orig.OGfx
import fr.mesabloo.heavymachdefense.orig.OSound
import fr.mesabloo.heavymachdefense.orig.OWorld
import fr.mesabloo.heavymachdefense.orig.OWorldActor
import fr.mesabloo.heavymachdefense.orig.launchSpecial
import fr.mesabloo.heavymachdefense.orig.origData
import fr.mesabloo.heavymachdefense.orig.targetMarker
import fr.mesabloo.heavymachdefense.world.GameWorld
import fr.mesabloo.heavymachdefense.world.UI_HEIGHT
import fr.mesabloo.heavymachdefense.world.UI_WIDTH
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import ktx.actors.alpha
import ktx.actors.setScrollFocus
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.properties.Delegates

class StageScreen(
    game: MainGame,
    private val level: Int,
    val save: GameSave,
    val saveIndex: Int,
    isLoading: Boolean = false
) :
    AbstractScreen(game, isLoading) {
    private companion object {
        const val TEMPORARY_CELL_UPGRADE_RATIO = 0.6f
        const val SLOT_MENU_WIDTH = 128f
        const val SLOT_MENU_HEIGHT = 710f
        const val LIFE_SCALE = 1000L

        // From the original game's stage clear code (-[DlgSummary initWithClear:], onClearStage):
        /** The stage clear bonus is this many Cr per stage number. */
        const val CLEAR_BONUS_PER_STAGE = 25L

        /** Chance (out of 40) of winning a new machine when clearing a stage for the first time. */
        const val NEW_MACHINE_CHANCE = 10

        val TURRET_BUILD_NAMES = mapOf(
            TurretKind.RIFLE to "RifleTurret",
            TurretKind.MISSILE to "MissileTurret",
            TurretKind.VULCAN to "Vulcan",
            TurretKind.PLASMA to "PlasmaCannon",
            TurretKind.ION to "IonCannon",
            TurretKind.LASER to "LaserTurret",
        )

    }

    private lateinit var buildQueue: BuildQueue
    private lateinit var allyBase: AllyBase
    private lateinit var gameWorld: GameWorld

    private val upgrades: Upgrades = Json.decodeFromString(Gdx.files.internal("data/upgrades.json").readString())
    private val builds: Builds = Json {
        allowStructuredMapKeys = true // this is because we store 'Pair's as 'HashMap' keys
    }.decodeFromString(Gdx.files.internal("data/build-info.json").readString())
    private val specials: Specials = Json.decodeFromString(Gdx.files.internal("data/special-info.json").readString())

    private var upgradeMenuShown: Boolean = false

    private lateinit var title: Title
    private lateinit var terrain: Terrain

    // HP of both bases, out of LIFE_SCALE, for the HP gauges
    private var playerLife: Long = LIFE_SCALE
    private var enemyLife: Long = LIFE_SCALE

    /** The battle: a port of the original game's (see `fr.mesabloo.heavymachdefense.orig`). */
    private lateinit var world: OWorld
    private var resultShown = false

    /** A turret waiting for the player to tap where it should be built (-[DlgBuildMach buildMach:]). */
    private var pendingTurret: TurretBuildSlot? = null

    private val menuTweenManager = TweenManager()

    private var maxCells: Long
    private var currentCells: Long
    private var temporaryCellUpgradesCount: Long = 0
    private var temporaryCellUpgradeCost: Long

    private var cellResearchMultiplier: Float
    private var crResearchMultiplier: Float
    private var buildTimeMultiplier: Float

    private var baseDefenseLevel by Delegates.observable(1) { _, old, new ->
        if (!this.isLoading && old != new) {
            this.allyBase.defLevel = new
        }
    }
    private var baseAttackLevel by Delegates.observable(1) { _, old, new ->
        if (!this.isLoading && old != new) {
            this.allyBase.atkLevel = new
        }
    }

    private lateinit var systemMenu: SystemMenu
    private lateinit var unitUpgradeMenu: UnitUpgradeMenu
    private lateinit var specialAttackMenu: SpecialAttackMenu

    /** The special attack waiting for the player to tap where it should hit, if any. */
    private var armedSpecial: SpecialKind? = null
    private lateinit var specialHint: Label

    private var backgroundMusicVolume: Float = 1.0f
    private var effectsVolume: Float = 1.0f

    private lateinit var upgradeEquipButton: UpgradeEquipment

    private var currentMenuKind by Delegates.observable(StageAssetsManager.UI.TitleKind.BUILD_MACH) { _, old, new ->
        if (old != new) {
            this.upgradeEquipButton.kind = new
            // the original hides the Upgrade & Equip button in formation mode
            this.upgradeEquipButton.isVisible = new != StageAssetsManager.UI.TitleKind.FORMATION
            this.title.kind = new
        }
    }

    private lateinit var machineSlots: Group
    private lateinit var specialSlots: Group
    private lateinit var formationSlots: Group

    init {
        this.maxCells = this.upgrades.cell_storage[this.save.mainUpgrades[UpgradeKind.CELL_STORAGE]?.minus(1)
            ?: 0].storage * 2f.pow(this.temporaryCellUpgradesCount.toFloat()).toLong()
        this.temporaryCellUpgradeCost = (this.maxCells * TEMPORARY_CELL_UPGRADE_RATIO).toLong()
        this.currentCells = this.maxCells * 2 / 5

        this.cellResearchMultiplier =
            this.upgrades.cell_research[this.save.mainUpgrades[UpgradeKind.CELL_RESEARCH]?.minus(1) ?: 0].multiplier
        this.crResearchMultiplier =
            this.upgrades.cr_research[this.save.mainUpgrades[UpgradeKind.CR_RESEARCH]?.minus(1) ?: 0].multiplier
        this.buildTimeMultiplier =
            this.upgrades.build_time[this.save.mainUpgrades[UpgradeKind.BUILD_TIME]?.minus(1) ?: 0].multiplier
    }

    override fun show() {
        super.show()

        if (this.isLoading)
            return

        this.systemMenu = SystemMenu(this::backgroundMusicVolume, this::effectsVolume, this)

        lateinit var scrollpane: ScrollPane
        this.background.addActor(ScrollPane(Terrain().also {
            this.terrain = it
        }).also {
            scrollpane = it
            this.scrollpane = it

            val yOffset = 180f

            it.setBounds(128f, yOffset, 512f, UI_HEIGHT - yOffset)
            it.setSmoothScrolling(true)
            it.setScrollbarsVisible(false)
            it.setScrollingDisabled(true, false)
            it.setOverscroll(false, false)

            it.layout()
            it.scrollTo(0f, 0f, 512f, 1024f - yOffset)
            //it.layout()
        })

        this.background.addActor(HpGauges(this::playerLife, this::enemyLife).also {
            it.setPosition(128f, UI_HEIGHT - it.height - 3f)
        })
        this.background.addActor(BuildSlot().also {
            it.setPosition(0f, 0f)
        })
        this.background.addActor(MachSlot().also {
            it.setPosition(UI_WIDTH - it.width, 57f)
        })
        this.background.addActor(CellCounter(this::maxCells, this::currentCells, this::cellResearchMultiplier).also {
            it.setPosition(652f, 995f)
        })
        this.background.addActor(
            CellTemporaryUpgrade(
                this::currentCells,
                this::temporaryCellUpgradeCost,
                this::temporaryCellUpgradesCount
            ).also {
                it.setPosition(630f, 972f)
            })

        this.background.addActor(BuildQueue(this::upgradeMenuShown, this.upgrades, this.save).also {
            this.buildQueue = it

            it.height = 508f
            it.width = 64f
            it.setPosition(22f, 692f - it.height)
        })

        this.background.addActor(Group().also {
            this.machineSlots = it

            var currentY = SLOT_MENU_HEIGHT - 76f
            for (slot in this.save.buildSlots) {
                it.addActor(when (slot) {
                    is MachineSlot -> MachineBuildSlot(
                        slot,
                        this.save,
                        this.builds,
                        this::currentCells,
                        this.buildQueue
                    )
                    is TurretSlot -> TurretBuildSlot(
                        slot,
                        this.save,
                        this.builds,
                        this::currentCells,
                        this.buildQueue
                    )
                    else -> TODO()
                }.also {
                    it.setPosition(40f, currentY)

                    if (it is TurretBuildSlot) {
                        it.addListener(object : ClickListener() {
                            override fun clicked(event: InputEvent?, x: Float, y: Float) {
                                (event?.listenerActor as? TurretBuildSlot)?.let { slot -> this@StageScreen.chooseTurretSpot(slot) }
                            }
                        })
                    }
                    it.addListener(
                        BuildMachineIfPossible(
                            it,
                            this::currentCells,
                            this.buildQueue,
                            this.builds,
                            this::upgradeMenuShown
                        )
                    )
                })

                currentY -= 102f
            }

            it.setPosition(640f, 966f - SLOT_MENU_HEIGHT)
            it.setSize(SLOT_MENU_WIDTH, SLOT_MENU_HEIGHT)

            it.alpha = 1f
            it.touchable = Touchable.enabled
        })
        this.background.addActor(Group().also {
            this.specialSlots = it

            var currentY = SLOT_MENU_HEIGHT - 76f
            for (slot in this.save.specialSlots) {
                it.addActor(when (slot) {
                    is SpecialSlot -> SpecialBuildSlot(slot, this.save, this.specials)
                    else -> TODO()
                }.also {
                    it.setPosition(40f, currentY)

                    // tap a special attack to arm it (tap again to cancel), then tap the map to fire it
                    it.addListener(object : ClickListener() {
                        override fun clicked(event: InputEvent?, x: Float, y: Float) {
                            val screen = this@StageScreen
                            val slot = event?.listenerActor as? SpecialBuildSlot ?: return
                            if (screen.upgradeMenuShown || slot.isDisabled) return
                            screen.armedSpecial = if (screen.armedSpecial == slot.kind) null else slot.kind
                        }
                    })

                })

                currentY -= 102f
            }

            it.setPosition(640f, 966f - SLOT_MENU_HEIGHT)
            it.setSize(SLOT_MENU_WIDTH, SLOT_MENU_HEIGHT)

            it.alpha = 0f
            it.touchable = Touchable.disabled
        })

        // Formation: one button that orders the walking units to regroup (-[GobWorld setOrder:] 0)
        this.background.addActor(Group().also { group ->
            this.formationSlots = group
            group.addActor(Group().also { slot ->
                slot.addActor(com.badlogic.gdx.scenes.scene2d.ui.Image(stageAssetsManager.get(StageAssetsManager.UI.BUILD_SLOT_BACKGROUND)))
                OGfx.texture("FormationIcon_01")?.let { texture ->
                    slot.addActor(com.badlogic.gdx.scenes.scene2d.ui.Image(texture).also {
                        it.setPosition(80f - it.width / 2f, 42f - it.height / 2f)
                        it.touchable = Touchable.disabled
                    })
                }
                slot.setSize(128f, 96f)
                slot.setPosition(40f, SLOT_MENU_HEIGHT - 76f)
                slot.addListener(object : ClickListener() {
                    override fun clicked(event: InputEvent?, x: Float, y: Float) {
                        if (this@StageScreen.upgradeMenuShown) return
                        this@StageScreen.world.setOrder(0)
                    }
                })
            })
            group.setPosition(640f, 966f - SLOT_MENU_HEIGHT)
            group.setSize(SLOT_MENU_WIDTH, SLOT_MENU_HEIGHT)
            group.alpha = 0f
            group.touchable = Touchable.disabled
        })

        this.specialAttackMenu = SpecialAttackMenu(this.save)
        this.unitUpgradeMenu = UnitUpgradeMenu(this.save) {
            // show the new levels in the build slots
            this.machineSlots.children.filterIsInstance<MachineBuildSlot>().forEach { slot ->
                slot.level = this.save.machineUpgrades[slot.kind] ?: 1
            }
        }

        this.background.addActor(UpgradeEquipment(this.currentMenuKind).also {
            this.upgradeEquipButton = it

            it.addListener(object : ClickListener() {
                override fun clicked(event: InputEvent?, x: Float, y: Float) {
                    val screen = this@StageScreen
                    if (screen.upgradeMenuShown) return
                    val menu = when (screen.currentMenuKind) {
                        StageAssetsManager.UI.TitleKind.BUILD_MACH -> screen.unitUpgradeMenu
                        StageAssetsManager.UI.TitleKind.SPECIAL_ATTACK -> screen.specialAttackMenu
                        StageAssetsManager.UI.TitleKind.FORMATION -> return
                    }
                    menu.zIndex = 500000000
                    menu.show(screen.ui)
                }
            })

            it.setPosition(650f, 180f)
        })

        val controlsGroup = Group()

        controlsGroup.addActor(Controls().also {
            it.setPosition(0f, 512f)
        })
        controlsGroup.addActor(StageNumber(level).also {
            it.setPosition(142f - it.width / 2f, 79f + 512f)
        })
        controlsGroup.addActor(Credits(save::credits).also {
            it.setPosition(176f - it.width, 30f + 512f)
        })
        controlsGroup.addActor(MenuButton().also {
            it.setPosition(587f, 89f + 512f)

            it.addListener(ShowSystemMenu(this.systemMenu, this.ui, this::upgradeMenuShown))
        })
        controlsGroup.addActor(BaseUpgradeButton().also {
            it.setPosition(587f, 22f + 512f)
            it.addListener(ShowUpgradeMenu(this.menuTweenManager, controlsGroup, scrollpane, this::upgradeMenuShown))
        })
        controlsGroup.addActor(Title(this.currentMenuKind).also {
            this.title = it

            it.setPosition(UI_WIDTH / 2f - it.width / 2f + 3f, 130f + 512f)
        })

        controlsGroup.addActor(BuildMachMenuButton().also {
            it.setPosition(UI_WIDTH / 2f - it.width / 2f - 90f, 47f + 512f)
            it.addListener(RemoveClickIfUpgradeMenuShown(this::upgradeMenuShown))
            it.addListener(ResetAnimationsForOthers(controlsGroup, it))
            it.addListener(PlayAnimation(it))
            it.addListener(ShowSideMenu(this::currentMenuKind, StageAssetsManager.UI.TitleKind.BUILD_MACH, this.machineSlots, this.specialSlots, this.formationSlots))

            animationManager.setCurrentKeyframe(it.animationId, 7)
        })
        controlsGroup.addActor(SpecialAttackMenuButton().also {
            it.setPosition(UI_WIDTH / 2f - it.width / 2f + 2f, 47f + 512f)
            it.addListener(RemoveClickIfUpgradeMenuShown(this::upgradeMenuShown))
            it.addListener(ResetAnimationsForOthers(controlsGroup, it))
            it.addListener(PlayAnimation(it))
            it.addListener(ShowSideMenu(this::currentMenuKind, StageAssetsManager.UI.TitleKind.SPECIAL_ATTACK, this.specialSlots, this.machineSlots, this.formationSlots))

            animationManager.setCurrentKeyframe(it.animationId, 0)
        })
        controlsGroup.addActor(FormationMenuButton().also {
            it.setPosition(UI_WIDTH / 2f - it.width / 2f + 94f, 47f + 512f)
            it.addListener(RemoveClickIfUpgradeMenuShown(this::upgradeMenuShown))
            it.addListener(ResetAnimationsForOthers(controlsGroup, it))
            it.addListener(PlayAnimation(it))
            it.addListener(ShowSideMenu(this::currentMenuKind, StageAssetsManager.UI.TitleKind.FORMATION, this.formationSlots, this.machineSlots, this.specialSlots))

            animationManager.setCurrentKeyframe(it.animationId, 0)
        })
        controlsGroup.addActor(
            UpgradeMenu(
                this.save,
                this.upgrades,
                ShowUpgradeMenu(this.menuTweenManager, controlsGroup, scrollpane, this::upgradeMenuShown)
            ).also {
                it.setPosition(0f, -512f + 512f)
            })

        controlsGroup.setPosition(0f, -512f)

        this.background.addActor(controlsGroup)

        this.terrain.setScrollFocus(true)

        this.gameWorld = GameWorld(this.terrain)

        this.buildQueue.onItemBuilt = { item -> this.onItemBuilt(item) }

        createTerrainBody(this.gameWorld)
        val (allyBase, enemyBase) = createBases(this.gameWorld, this.upgrades, this::save)
        this.allyBase = allyBase
        // the bases are drawn by the battle from the original's parts; these actors only place the radar marks
        allyBase.isVisible = false
        enemyBase.isVisible = false

        this.world = OWorld(
            this.level - 1,
            this.save.stageClears[this.level] ?: 0,
            (this.save.mainUpgrades[UpgradeKind.BASE_DEFENSE] ?: 1).coerceIn(1, 7),
            (this.save.mainUpgrades[UpgradeKind.BASE_CANNON] ?: 1).coerceIn(1, 7),
            this.allyBaseHp(),
        )
        this.world.crResearch = this.crResearchMultiplier
        this.world.onCredits = { count -> this.save.credits += count }
        this.world.onMineral = { count -> this.currentCells = min(this.maxCells, this.currentCells + count) }
        this.terrain.addActor(OWorldActor(this.world))

        // an armed special attack fires where the player taps the map, and a chosen turret is built there
        this.terrain.addListener(object : ClickListener() {
            override fun clicked(event: InputEvent?, x: Float, y: Float) {
                val screen = this@StageScreen
                if (screen.world.outcome != null) return
                // screen units to the world's points
                val worldX = (x - OWorldActor.OFFSET_X) / fr.mesabloo.heavymachdefense.orig.OGfx.unitsPerPoint
                val worldY = (y - OWorldActor.OFFSET_Y) / fr.mesabloo.heavymachdefense.orig.OGfx.unitsPerPoint

                screen.pendingTurret?.let { slot ->
                    screen.pendingTurret = null
                    screen.placeTurret(slot, worldX, worldY)
                    return
                }

                val kind = screen.armedSpecial ?: return
                val count = screen.save.specialCount[kind] ?: 0
                screen.armedSpecial = null
                if (count <= 0) return

                val level = (screen.save.specialUpgrades[kind] ?: 1).coerceIn(1, combatData.specialMaxLevel(kind))
                screen.save.specialCount[kind] = count - 1
                screen.world.launchSpecial(kind.iconTilePrefix + level, worldX, worldY)
            }
        })

        this.background.addActor(Label("Tap the map to launch the attack", Label.LabelStyle().also {
            it.font = fontManager.bitmapFonts[FontManager.TREBUCHET_MS_BOLD_18]
            it.fontColor = Color.YELLOW
        }).also {
            this.specialHint = it
            it.setPosition(128f + 256f - it.prefWidth / 2f, 200f)
            it.touchable = Touchable.disabled
            it.isVisible = false
        })

        this.background.addActor(Radar(scrollpane).also {
            it.setPosition(22f, 698f)
        })
    }

    override fun render(delta: Float) {
        this.menuTweenManager.update(delta)

        // update cell storage capacity
        this.maxCells =
            this.upgrades.cell_storage[this.save.mainUpgrades[UpgradeKind.CELL_STORAGE]?.minus(1)
                ?: 0].storage * 2f.pow(this.temporaryCellUpgradesCount.toFloat()).toLong()
        this.temporaryCellUpgradeCost = (this.maxCells * TEMPORARY_CELL_UPGRADE_RATIO).toLong()

        this.cellResearchMultiplier =
            this.upgrades.cell_research[this.save.mainUpgrades[UpgradeKind.CELL_RESEARCH]?.minus(1) ?: 0].multiplier
        this.crResearchMultiplier =
            this.upgrades.cr_research[this.save.mainUpgrades[UpgradeKind.CR_RESEARCH]?.minus(1) ?: 0].multiplier
        this.buildTimeMultiplier =
            this.upgrades.build_time[this.save.mainUpgrades[UpgradeKind.BUILD_TIME]?.minus(1) ?: 0].multiplier

        this.baseDefenseLevel = this.save.mainUpgrades[UpgradeKind.BASE_DEFENSE] ?: 1
        this.baseAttackLevel = this.save.mainUpgrades[UpgradeKind.BASE_CANNON] ?: 1

        super.render(delta)

        if (!this.isLoading) {
            this.gameWorld.render(delta)

            if (!cellMiningTimer.isPaused && !cellMiningTimer.isStopped) {
                this.world.changeBaseHp(this.allyBaseHp())
                val cannon = (this.save.mainUpgrades[UpgradeKind.BASE_CANNON] ?: 1).coerceIn(1, 7)
                if (cannon != this.worldCannonLevel) {
                    this.worldCannonLevel = cannon
                    this.world.changeBaseCannon(cannon)
                }
                this.world.crResearch = this.crResearchMultiplier
                OSound.volume = this.effectsVolume
                this.world.listenerY = (this.scrollpane.scrollY.let { 2048f - it - this.scrollpane.height / 2f } - OWorldActor.OFFSET_Y) /
                    fr.mesabloo.heavymachdefense.orig.OGfx.unitsPerPoint
                this.world.update(delta)

                this.world.outcome?.let { outcome ->
                    if (!this.resultShown) {
                        this.resultShown = true
                        this.showResult(outcome)
                    }
                }
            }

            this.specialHint.isVisible = this.armedSpecial != null || this.pendingTurret != null
            this.specialHint.setText(if (this.pendingTurret != null) "Tap the map to place the turret" else "Tap the map to launch the attack")
            this.specialHint.toFront()

            val base = this.world.playerBase
            val enemyBase = this.world.enemyBase
            this.playerLife = (base.hp.coerceAtLeast(0).toFloat() / base.hpMax.coerceAtLeast(1) * LIFE_SCALE).toLong()
            this.enemyLife = (enemyBase.hp.coerceAtLeast(0).toFloat() / enemyBase.hpMax.coerceAtLeast(1) * LIFE_SCALE).toLong()
        }
    }

    private fun showResult(outcome: OWorld.Outcome) {
        val seconds = this.world.time.toInt()
        val lines = mutableListOf(
            "Kill Count : ${this.world.killCount}",
            "Dead Count : ${this.world.deadCount}",
            "Play Time : ${seconds / 60}' ${(seconds % 60).toString().padStart(2, '0')}\"",
        )

        val title = if (outcome == OWorld.Outcome.WON) {
            val bonus = CLEAR_BONUS_PER_STAGE * this.level
            this.save.credits += bonus
            lines.add("Stage Clear Bonus! $bonus cr")

            val previousClears = this.save.stageClears[this.level] ?: 0
            this.save.stageClears[this.level] = previousClears + 1
            this.save.lastStageCompleted = max(this.save.lastStageCompleted, this.level)

            if (previousClears == 0) {

                if (MathUtils.random(39) < NEW_MACHINE_CHANCE) {
                    this.pickNewMachine()?.let { kind ->
                        this.save.buildSlots.add(MachineSlot(kind))
                        lines.add("You've got a new Mach: ${kind.machineName}!")
                    }
                }
            }

            "Stage Clear"
        } else {
            "Stage Failed"
        }

        StageResult(this, title, lines).also {
            it.zIndex = 500000000
            it.show(this.ui)
        }
    }

    /** Picks a machine the player does not have yet, weighted by the original's chances (MachRegen). */
    private fun pickNewMachine(): MachineKind? {
        val owned = this.save.buildSlots.filterIsInstance<MachineSlot>().map { it.kind }.toSet()
        val candidates = combatData.newMachines.filterKeys { it !in owned }.filterValues { it > 0f }
        if (candidates.isEmpty()) return null

        var roll = MathUtils.random(candidates.values.sum())
        for ((kind, weight) in candidates) {
            roll -= weight
            if (roll <= 0f) return kind
        }
        return candidates.keys.last()
    }

    private fun allyBaseHp(): Int =
        combatData.bases.allyHp[((this.save.mainUpgrades[UpgradeKind.BASE_DEFENSE] ?: 1) - 1).coerceIn(0, 6)]

    private var worldCannonLevel = 0
    private lateinit var scrollpane: ScrollPane

    /**
     * -[BuildItem tick]: a finished unit walks in from the bottom edge of the map, at a random spot up to
     * 220 pixels either side of the middle; tankers come in at the middle; a turret's builder bot flies from
     * there to the turret's spot.
     */
    private fun onItemBuilt(item: BuildItem) {
        if (this.world.outcome != null) return
        val bottom = -this.world.mapHalfLen
        when (item) {
            is BuildMachineItem -> {
                if (item.kind == MachineKind.TANKER) {
                    this.world.addPlayerMachWithName("Tanker_%02d".format(item.level), 0f, bottom)
                } else {
                    val row = origData.machBuildParts.firstOrNull {
                        it["MachName"]?.trim() == "%s_%02d".format(fr.mesabloo.heavymachdefense.orig.MACHINE_BUILD_NAMES[item.kind], item.level)
                    } ?: return
                    val body = origData.item(row["Armor"]!!.trim()) ?: return
                    val weapon = origData.item(row["Weapon"]!!.trim()) ?: return
                    val foot = origData.item(row["Foot"]!!.trim()) ?: return
                    val size = row["Size"]?.trim()?.toFloatOrNull()?.toInt() ?: 20
                    // -[BuildItem tick]: x = (random * 440 - 220) * deviceScale
                    val x = (fr.mesabloo.heavymachdefense.orig.ORandom.next01() * 440f + -220f) * this.world.deviceScale
                    this.world.addPlayerMachWithParts(body, foot, weapon, size, x, bottom)
                }
            }
            is BuildTurretItem -> {
                val row = origData.machBuildName.firstOrNull {
                    it["MachName"]?.trim() == "%s_%02d".format(TURRET_BUILD_NAMES[item.kind], item.level)
                } ?: return
                val bot = row["Bot"]?.trim().orEmpty()
                val turret = row["Turret"]?.trim().orEmpty()
                if (bot.isEmpty() || bot == "-") {
                    this.world.addPlayerMachWithName(turret, 0f, bottom)
                } else {
                    val builder = this.world.addPlayerMachWithName(bot, 0f, bottom)
                    builder.postBuild = turret
                    builder.setDestPos(item.x, item.y)
                }
            }
        }
        OSound.play(17)
    }

    /** -[DlgBuildMach setAttackPos:]: queues the turret for the tapped spot and marks it. */
    private fun placeTurret(slot: TurretBuildSlot, x: Float, y: Float) {
        if (slot.isDisabled || this.currentCells < slot.cellCost) return
        this.currentCells -= slot.cellCost
        this.buildQueue.build(BuildTurretItem(slot.kind, slot.level, this.builds).also {
            it.x = x
            it.y = y
        })
        targetMarker(this.world, x, y, 3f)
    }

    /** Asks for the spot of a turret whose build slot was tapped. */
    fun chooseTurretSpot(slot: TurretBuildSlot) {
        if (this.upgradeMenuShown || slot.isDisabled) return
        this.armedSpecial = null
        this.pendingTurret = if (this.pendingTurret === slot) null else slot
    }

    override fun pause() {
        super.pause()

        cellMiningTimer.stop()
    }

    override fun resume() {
        super.resume()

        cellMiningTimer.start()
    }

    override fun dispose() {
        super.dispose()

        this.gameWorld.dispose()

        animationManager.dispose()
        stageAssetsManager.dispose()
        OGfx.dispose()
        OSound.dispose()

        cellMiningTimer.clear()
    }
}