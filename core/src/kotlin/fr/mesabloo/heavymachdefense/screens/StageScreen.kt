package fr.mesabloo.heavymachdefense.screens

import com.badlogic.gdx.scenes.scene2d.Actor

import fr.mesabloo.heavymachdefense.ui.stage.HelpOverlay

import fr.mesabloo.heavymachdefense.ui.stage.MessageBox

import fr.mesabloo.heavymachdefense.data.Equipment
import fr.mesabloo.heavymachdefense.orig.ORandom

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
import fr.mesabloo.heavymachdefense.orig.OMachModelActor
import fr.mesabloo.heavymachdefense.orig.machinePicture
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

        /** How far the right column (-[GuiGame init] baseBuildSlot) moves from its iPad place, in pixels. */
        const val RIGHT_COLUMN_X = -128f
        const val RIGHT_COLUMN_Y = -64f

        /**
         * The centre of the bottom bar, in pixels: -[GuiGame tick] keeps GameUI_BG at uiDefaultPos - 4 =
         * -182 points from the screen centre.
         */
        const val BAR_X = 320f
        const val BAR_Y = 116f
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
    /** Cells before the battle exists; afterwards the battle's own count (-[GobWorld processGameRule]). */
    private var startCells: Long = 0
    private var currentCells: Long
        get() = if (this::world.isInitialized) this.world.mineral.toLong() else this.startCells
        set(value) {
            if (this::world.isInitialized) this.world.mineral = value.toFloat() else this.startCells = value
        }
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
    private val messageBox = MessageBox { if (this::world.isInitialized) this.world.time else 0f }
    private var shownWaitMessage: String? = null
    /** The help is open: the battle waits (GuiHelp pauses the world). */
    private var helpOpen = false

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
        this.maxCells = this.cellCap().toLong()
        this.temporaryCellUpgradeCost = (this.cellCap() * TEMPORARY_CELL_UPGRADE_RATIO).toInt().toLong()
        this.currentCells = (this.cellCap() * 0.4f).toLong()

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

            // -[GobWorld setStage:] / -[GobWorld init] on iPhone: the camera sits at x = 32 points, so the
            // 256-point-wide map fills the screen from x = 0 to 256 points (0 to 512 pixels). -[GuiGame tick] sets
            // the camera's bottom margin (-[GobWorld setUIPos:]) to the bar's y plus uiWorldMargin:
            // -182 + 240 = 58 points, so the map's bottom stops 116 pixels above the bottom of the screen
            val yOffset = 116f

            it.setBounds(0f, yOffset, 512f, UI_HEIGHT - yOffset)
            it.setSmoothScrolling(true)
            it.setScrollbarsVisible(false)
            it.setScrollingDisabled(true, false)
            it.setOverscroll(false, false)

            it.layout()
            it.scrollTo(0f, 0f, 512f, UI_HEIGHT - yOffset)
            //it.layout()
        })

        // -[GuiGame init] on iPhone, converted to pixels from the bottom left (points from the screen centre
        // (160, 240), times 2). The right column (baseBuildSlot) is anchored at (96, 12) points: 128 pixels left
        // of and 64 below its iPad anchor, so its contents keep their iPad offsets, moved by RIGHT_COLUMN.
        // The iPad-only left column (GameUI_BuildSlot) and the title (UiTitle) are not on iPhone.
        this.background.addActor(HpGauges(this::playerLife, this::enemyLife, gap = 12f).also {
            // GameUI_HpGauge halves at (-102, 231) and (32, 231) points: centres (116, 942) and (384, 942)
            it.setPosition(116f - 128f, 942f - it.height / 2f)
        })
        this.background.addActor(MachSlot().also {
            it.setPosition(UI_WIDTH + 128f - it.width + RIGHT_COLUMN_X, 57f + RIGHT_COLUMN_Y)
        })
        this.background.addActor(CellCounter(this::maxCells, this::currentCells, this::cellResearchMultiplier).also {
            it.setPosition(652f + RIGHT_COLUMN_X, 995f + RIGHT_COLUMN_Y)
        })
        this.background.addActor(
            CellTemporaryUpgrade(
                this::currentCells,
                this::temporaryCellUpgradeCost,
                this::temporaryCellUpgradesCount
            ).also {
                it.setPosition(630f + RIGHT_COLUMN_X, 972f + RIGHT_COLUMN_Y)
            })

        this.background.addActor(BuildQueue(this::upgradeMenuShown, this.upgrades, this.save).also {
            this.buildQueue = it

            it.height = 508f
            it.width = 64f
            // WndBuildSlot: (-328, 140) from the centre on iPad, (68, 188) points on iPhone: 400 pixels right
            // and 204 up from its iPad place
            it.setPosition(22f + 400f, 692f + 204f - it.height)
        })

        this.background.addActor(Group().also {
            this.machineSlots = it
            this.fillMachineSlots(it)

            it.setPosition(640f + RIGHT_COLUMN_X, 966f + RIGHT_COLUMN_Y - SLOT_MENU_HEIGHT)
            it.setSize(SLOT_MENU_WIDTH, SLOT_MENU_HEIGHT)

            it.alpha = 1f
            it.touchable = Touchable.enabled
        })
        this.background.addActor(Group().also {
            this.specialSlots = it
            this.fillSpecialSlots(it)

            it.setPosition(640f + RIGHT_COLUMN_X, 966f + RIGHT_COLUMN_Y - SLOT_MENU_HEIGHT)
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
            group.setPosition(640f + RIGHT_COLUMN_X, 966f + RIGHT_COLUMN_Y - SLOT_MENU_HEIGHT)
            group.setSize(SLOT_MENU_WIDTH, SLOT_MENU_HEIGHT)
            group.alpha = 0f
            group.touchable = Touchable.disabled
        })

        // the equipment menus change installed sets and levels: the battle's buttons follow
        this.specialAttackMenu = SpecialAttackMenu(this.save) {
            this.fillSpecialSlots(this.specialSlots)
        }
        this.unitUpgradeMenu = UnitUpgradeMenu(this.save) {
            this.fillMachineSlots(this.machineSlots)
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

            // Btn_UpgradeEquip at (37, -178) points from the right column's anchor: centre (586, 148)
            it.setPosition(650f + RIGHT_COLUMN_X, 180f + RIGHT_COLUMN_Y)
        })

        val controlsGroup = Group()

        // the bar (GameUI_BG: iPon_GameUI_BG@2x on a retina iPhone) is centred at (0, -178) points from the
        // screen centre: (320, 124) pixels; its contents are placed from that centre (BAR_X, BAR_Y)
        controlsGroup.addActor(com.badlogic.gdx.scenes.scene2d.ui.Image(OGfx.texture("iPon_GameUI_BG@2x")).also {
            it.touchable = Touchable.disabled
            it.setPosition(BAR_X - it.width / 2f, BAR_Y - it.height / 2f + 512f)
        })
        controlsGroup.addActor(StageNumber(level).also {
            // NumSet_Stage at (-96, -28) points from the bar, centred (align 0.5)
            it.setPosition(BAR_X - 192f - it.width / 2f, BAR_Y - 56f - it.height / 2f + 512f)
        })
        controlsGroup.addActor(Credits(save::credits).also {
            // NumSet_Cr at (-88, -49) points from the bar, right-aligned (align 1)
            it.setPosition(BAR_X - 176f - it.width, BAR_Y - 98f - it.height / 2f + 512f)
        })
        controlsGroup.addActor(MenuButton().also {
            // QuickBtn tile 0 at (124, -28) points from the bar
            it.setPosition(BAR_X + 248f - it.width / 2f, BAR_Y - 56f - it.height / 2f + 512f)

            it.addListener(ShowSystemMenu(this.systemMenu, this.ui, this::upgradeMenuShown))
        })
        controlsGroup.addActor(BaseUpgradeButton().also {
            // QuickBtn tile 2 at (124, -51) points from the bar
            it.setPosition(BAR_X + 248f - it.width / 2f, BAR_Y - 102f - it.height / 2f + 512f)
            it.addListener(ShowUpgradeMenu(this.menuTweenManager, controlsGroup, scrollpane, this::upgradeMenuShown))
        })
        // UiTitle is only drawn on iPad; the actor is kept (hidden) for the code that updates it
        controlsGroup.addActor(Title(this.currentMenuKind).also {
            this.title = it
            it.isVisible = false
        })

        controlsGroup.addActor(BuildMachMenuButton().also {
            // MachButton tiles at (-89, -50), (2, -50) and (97, -50) * deviceScale points from the bar
            it.setPosition(BAR_X - 89f - it.width / 2f, BAR_Y - 50f - it.height / 2f + 512f)
            it.addListener(RemoveClickIfUpgradeMenuShown(this::upgradeMenuShown))
            it.addListener(ResetAnimationsForOthers(controlsGroup, it))
            it.addListener(PlayAnimation(it))
            it.addListener(ShowSideMenu(this::currentMenuKind, StageAssetsManager.UI.TitleKind.BUILD_MACH, this.machineSlots, this.specialSlots, this.formationSlots))

            animationManager.setCurrentKeyframe(it.animationId, 7)
        })
        controlsGroup.addActor(SpecialAttackMenuButton().also {
            it.setPosition(BAR_X + 2f - it.width / 2f, BAR_Y - 50f - it.height / 2f + 512f)
            it.addListener(RemoveClickIfUpgradeMenuShown(this::upgradeMenuShown))
            it.addListener(ResetAnimationsForOthers(controlsGroup, it))
            it.addListener(PlayAnimation(it))
            it.addListener(ShowSideMenu(this::currentMenuKind, StageAssetsManager.UI.TitleKind.SPECIAL_ATTACK, this.specialSlots, this.machineSlots, this.formationSlots))

            animationManager.setCurrentKeyframe(it.animationId, 0)
        })
        controlsGroup.addActor(FormationMenuButton().also {
            it.setPosition(BAR_X + 97f - it.width / 2f, BAR_Y - 50f - it.height / 2f + 512f)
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
                // GameUI_BtmL at (-256, -384) * deviceScale points from the bar (and BtmR 256 pixels right of it):
                // its bottom left is 64 pixels left of and 4 below the iPad place
                it.setPosition(-64f, -12f)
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
        // -[GobWorld setStage:]: the battle starts with 40% of the cell cap; cells then come from the battle
        this.world.maxMineral = this.cellCap()
        this.world.mineralInc = this.cellResearchMultiplier
        this.world.mineral = this.world.maxMineral * 0.4f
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
                // -[DlgSpecialAttack setAttack]: a use is spent only when the attack goes off
                if (screen.world.launchSpecial(kind.iconTilePrefix + level, worldX, worldY)) {
                    screen.save.specialCount[kind] = count - 1
                    screen.fillSpecialSlots(screen.specialSlots)
                } else {
                    screen.messageBox.setMessage(MessageBox.description("NoMoreMach"), 0, true)
                }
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
        this.background.addActor(this.messageBox)

        // -[GobWorld setStage:]: the help opens (game paused) while the save's help counter is at most 4
        if (this.save.helpCount <= 4) {
            this.helpOpen = true
            this.ui.addActor(HelpOverlay("us") { this.helpOpen = false }.also { it.zIndex = 600000000 })
            this.save.helpCount += 5
        }

        // -[GuiGame init] on iPhone: DlgRadar at (-142, 158) points from the screen centre (160, 240), layer 9
        this.background.addActor(fr.mesabloo.heavymachdefense.orig.ORadar(this.world) {
            // the visible part of the map in world points: the scroll pane shows the terrain from
            // (height - scrollY - pane height) to (height - scrollY)
            val terrainHeight = this.scrollpane.actor.height
            val top = terrainHeight - this.scrollpane.scrollY
            val bottom = top - this.scrollpane.height
            val u = fr.mesabloo.heavymachdefense.orig.OGfx.unitsPerPoint
            ((bottom - OWorldActor.OFFSET_Y) / u) to ((top - OWorldActor.OFFSET_Y) / u)
        }.also {
            it.setPosition((160f - 142f) * 2f, (240f + 158f) * 2f)
        })
    }

    override fun render(delta: Float) {
        this.menuTweenManager.update(delta)

        // update cell storage capacity (-[GlobalInfo updateBaseUpgrade])
        this.maxCells = this.cellCap().toLong()
        this.temporaryCellUpgradeCost = (this.cellCap() * TEMPORARY_CELL_UPGRADE_RATIO).toInt().toLong()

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
                this.world.maxMineral = this.cellCap()
                this.world.mineralInc = this.cellResearchMultiplier
                OSound.volume = this.effectsVolume
                this.world.listenerY = (this.scrollpane.scrollY.let { 2048f - it - this.scrollpane.height / 2f } - OWorldActor.OFFSET_Y) /
                    fr.mesabloo.heavymachdefense.orig.OGfx.unitsPerPoint
                if (!this.helpOpen) this.world.update(delta)

                this.world.outcome?.let { outcome ->
                    if (!this.resultShown) {
                        this.resultShown = true
                        this.showResult(outcome)
                    }
                }
            }

            // -[DlgSpecialAttack setSelAttack:] / -[DlgBuildMach buildMach:]: "Tap to attack." / "Tap to build."
            // while waiting for a tap on the map; hidden once it is done
            this.specialHint.isVisible = false
            val waiting = when {
                this.pendingTurret != null -> "TapToTurretPos"
                this.armedSpecial != null -> "TapToAttackPos"
                else -> null
            }
            if (waiting != this.shownWaitMessage) {
                if (waiting != null) this.messageBox.setMessage(MessageBox.description(waiting), 0, false)
                else this.messageBox.hideMessage()
                this.shownWaitMessage = waiting
            }
            this.messageBox.toFront()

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

        var reward: com.badlogic.gdx.scenes.scene2d.ui.Table? = null
        val title = if (outcome == OWorld.Outcome.WON) {
            // -[DlgSummary initWithClear:] with the stage index n (from 0)
            val stage = this.level - 1
            val bonus = stage * 25L + 500L
            this.save.credits += bonus
            lines.add("Stage Clear Bonus! $bonus cr")

            val previousClears = this.save.stageClears[this.level] ?: 0
            if (previousClears <= 0) {
                // a first clear adds to the score, and gives a new build set one time in four (random() % 40
                // at most 9), or else (or when every set is owned) a special attack
                this.save.score += stage * 1000L + 1000L
                val newSet = if (ORandom.next() % 40 <= 9) Equipment.addNewMach(this.save) else null
                reward = if (newSet != null) this.newMachReward(newSet) else this.newItemReward()
            } else {
                reward = this.newItemReward()
            }
            this.fillMachineSlots(this.machineSlots)
            this.fillSpecialSlots(this.specialSlots)

            this.save.stageClears[this.level] = previousClears + 1
            this.save.lastStageCompleted = max(this.save.lastStageCompleted, this.level)

            "Stage Clear"
        } else {
            "Stage Failed"
        }

        StageResult(this, title, lines, reward).also {
            it.zIndex = 500000000
            it.show(this.ui)
        }
    }

    private fun rewardLabel(text: String, r: Int, g: Int, b: Int, font: String) =
        Label(text, Label.LabelStyle().also {
            it.font = fontManager.bitmapFonts[font]
            it.fontColor = Color(r / 255f, g / 255f, b / 255f, 1f)
        })

    /**
     * -[DlgSummary addNewMach] (after the draw in [Equipment.addNewMach]): "You've got a new Mach." in (160, 255, 255),
     * size 24, at (0, -220); the set's picture (MachBuildSet machTile) at (-80, -270) and its name in (255, 100, 100),
     * size 20, at (120, -270), points times deviceScale from the summary's top.
     */
    private fun newMachReward(name: String): com.badlogic.gdx.scenes.scene2d.ui.Table {
        val table = com.badlogic.gdx.scenes.scene2d.ui.Table()
        table.add(this.rewardLabel("You've got a new Mach.", 160, 255, 255, FontManager.TREBUCHET_MS_BOLD_18))
            .colspan(2).padBottom(8f).row()
        val picture: Actor? = when (val slot = Equipment.slotOf(name)) {
            is MachineSlot -> machinePicture(slot.kind, Equipment.level(this.save, slot), 60f)
            is TurretSlot -> origData.machBuildName.firstOrNull {
                it["MachName"]?.trim() == "%s_%02d".format(TurretBuildSlot.TURRET_ROW_NAMES[slot.kind], Equipment.level(this.save, slot))
            }?.get("Turret")?.trim()?.let { OMachModelActor.fromName(it, 60f) }
            else -> null
        }
        table.add(picture ?: Group()).size(64f, 64f).padRight(40f)
        table.add(this.rewardLabel(name, 255, 100, 100, FontManager.TREBUCHET_MS_BOLD_18))
        return table
    }

    /**
     * -[DlgSummary addNewItem]: some uses of a special attack (drawn in [Equipment.addNewItem]). Its name in
     * (255, 100, 100), size 20, at (0, -310), and one icon (Icon%05d of the set's ItemId) per use at
     * x = 40 - 40 * count + 80 * i, y = -260.
     */
    private fun newItemReward(): com.badlogic.gdx.scenes.scene2d.ui.Table {
        val (kind, count) = Equipment.addNewItem(this.save)
        val name = Equipment.SPECIAL_SETS[kind] ?: kind.name
        val level = Equipment.level(this.save, SpecialSlot(kind))
        val itemId = specialItemIds["%s_%02d".format(name, level)]
        val table = com.badlogic.gdx.scenes.scene2d.ui.Table()
        val icons = com.badlogic.gdx.scenes.scene2d.ui.Table()
        repeat(count) {
            val texture = itemId?.let { OGfx.texture("Icon$it") }
            // icons 80 points apart, centred
            icons.add(if (texture != null) com.badlogic.gdx.scenes.scene2d.ui.Image(texture) else Group())
                .width(80f * OGfx.unitsPerPoint * 0.5f)
        }
        table.add(icons).padBottom(8f).row()
        table.add(this.rewardLabel(name, 255, 100, 100, FontManager.TREBUCHET_MS_BOLD_18))
        return table
    }

    /** SpAttackList's ItemId of each attack set and level (the attackSet's icon). */
    private val specialItemIds: Map<String, String> by lazy {
        Json { ignoreUnknownKeys = true }.decodeFromString<List<Map<String, String>>>(
            Gdx.files.internal("data/original/SpAttackList.json").readString("UTF-8")
        ).associate { (it["AttackName"] ?: "").trim() to (it["ItemId"] ?: "").trim() }
    }

    private fun allyBaseHp(): Int =
        combatData.bases.allyHp[((this.save.mainUpgrades[UpgradeKind.BASE_DEFENSE] ?: 1) - 1).coerceIn(0, 6)]

    /** The battle's build buttons: the installed build sets (-[DlgBuildMach refreshButtonsWithType:]). */
    private fun fillMachineSlots(group: Group) {
        group.clearChildren()
        val it = group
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
    }

    /** The battle's special attack buttons: the installed special attacks. */
    private fun fillSpecialSlots(group: Group) {
        group.clearChildren()
        val it = group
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
    }

    private var worldCannonLevel = 0

    /**
     * -[GlobalInfo updateBaseUpgrade]: the cell cap is CellStorage's Param plus that much again for each
     * temporary cell upgrade bought in this battle (and the next upgrade costs 60% of the cap, cut to a whole
     * number).
     */
    private fun cellCap(): Float {
        val storage = this.upgrades.cell_storage[this.save.mainUpgrades[UpgradeKind.CELL_STORAGE]?.minus(1) ?: 0].storage.toFloat()
        return storage + this.temporaryCellUpgradesCount.toFloat() * storage
    }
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

    /** Commands for the automatic play-through ([fr.mesabloo.heavymachdefense.SelfTest]); not used otherwise. */
    internal fun selfTest(command: String) {
        fun tap(actor: Actor, x: Float = 0f, y: Float = 0f) {
            for (listener in actor.listeners.toList()) {
                if (listener is ClickListener) {
                    listener.clicked(InputEvent().also { it.listenerActor = actor; it.target = actor }, x, y)
                }
            }
        }
        fun all(root: Actor): List<Actor> =
            listOf(root) + ((root as? Group)?.children?.toList()?.flatMap { all(it) } ?: emptyList())
        fun first(predicate: (Actor) -> Boolean) = all(this.ui.root).firstOrNull(predicate)

        when (command) {
            // a tap near the bottom of the help's main page closes it
            "closeHelp" -> first { it is HelpOverlay }?.let { tap(it, 320f, 10f) }
            "build" -> this.machineSlots.children.toList().filterIsInstance<MachineBuildSlot>().forEach { tap(it) }
            "unitMenu" -> { this.unitUpgradeMenu.zIndex = 500000000; this.unitUpgradeMenu.show(this.ui) }
            "specialMenu" -> { this.specialAttackMenu.zIndex = 500000000; this.specialAttackMenu.show(this.ui) }
            "hideMenus" -> listOf(this.unitUpgradeMenu, this.specialAttackMenu, this.systemMenu)
                .filter { it.stage != null }.forEach { it.hide() }
            "buildSide" -> first { it is BuildMachMenuButton }?.let { tap(it) }
            "specialSide" -> first { it is SpecialAttackMenuButton }?.let { tap(it) }
            "formationSide" -> first { it is FormationMenuButton }?.let { tap(it) }
            "baseUpgrade" -> first { it is BaseUpgradeButton }?.let { tap(it) }
            "systemMenu" -> first { it is MenuButton }?.let { tap(it) }
            // the enemy base falls: the battle's own rules end the stage
            "win" -> this.world.enemyBase.let { it.onDamage(it.hp, null) }
        }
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