package fr.mesabloo.heavymachdefense.orig

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * Port of GobWorld: the battle of one stage, in the original's world coordinates, which depend on the device
 * ([ODevice]): on iPad x runs from -256 to 256 and y from -1024 at the bottom to 1024 at the top; on iPhone
 * everything is halved (x from -128 to 128, y from -512 to 512, in points). The player's base is at the bottom.
 * The original advances it 60 times a second, adding 0.0166 to its clock each time; [update] does the same.
 *
 * @param stageIndex the stage, from 0 (the original's index)
 * @param previousClears how many times this stage was cleared before (makes it start harder)
 */
class OWorld(
    val stageIndex: Int,
    previousClears: Int,
    /** BaseDefense level (1 to 7): the base's image and hit points. */
    private val baseDefenseLevel: Int,
    /** BaseCannon level (1 to 7): the base's cannons. */
    private val baseCannonLevel: Int,
    /** The base's hit points (BaseDefense's Param). */
    baseHp: Int,
) {
    companion object {
        const val PARTICLES = 256
    }

    // -[GobWorld init]: the sizes of the world and of the screen around it, by device
    /** -[GobWorld deviceScale]: 1 on iPad, 0.5 on iPhone. */
    val deviceScale = ODevice.scale
    /** -[GobWorld mapLen]: the map's height (2048 on iPad, 1024 on iPhone). */
    val mapLen = if (ODevice.isPad) 2048f else 1024f
    /** -[GobWorld mapHalfLen] */
    val mapHalfLen = if (ODevice.isPad) 1024f else 512f
    /** The screen x where the battlefield starts and ends (the HUD column is to the right). */
    val leftUIPos = if (ODevice.isPad) 128f else 0f
    val rightUIPos = if (ODevice.isPad) 640f else 256f
    /** The screen y of the camera's centre. */
    val camCenter = if (ODevice.isPad) 512f else 240f
    /** Where the radar is drawn on screen, and its size. */
    val radarPos = if (ODevice.isPad) Vec(55f, 824f) else Vec(18f, 398f)
    val radarSize = if (ODevice.isPad) Vec(32f, 128f) else Vec(16f, 64f)
    /** The collision grid's cell size: 128 * deviceScale. */
    val colUnitSize = this.deviceScale * 128f

    enum class Outcome { WON, LOST }

    var time = 0f
        private set
    var outcome: Outcome? = null
        private set
    var killCount = 0
        private set
    var deadCount = 0
        private set
    /** The highest unit this frame (-[GobWorld setTopPlayerPos:]), used by the formation order. */
    var topPlayerPos = -800f
    /** -[GobWorld setStage:]: the attack line is 50 * deviceScale below the top of the map. */
    val attackLineY = this.mapHalfLen - this.deviceScale * 50f

    val players = mutableListOf<OMach>()
    val enemies = mutableListOf<OMach>()
    val bullets = mutableListOf<OBullet>()
    val items = mutableListOf<OFieldItem>()
    val trails = mutableListOf<OTrail>()
    val strikes = mutableListOf<OAirStrike>()
    private val spawners = mutableListOf<OSpawner>()
    val particles = List(PARTICLES) { OParticle(this) }
    // -[GobWorld addColVector:] registers each edge in a 4 x 16 collision grid.
    private val collisionGrid = List(16) { List(4) { mutableListOf<OColVector>() } }

    lateinit var playerBase: OPlayerMach
        private set
    lateinit var enemyBase: OEnemyMach
        private set

    /** Called when a unit picks up Cr / cells (-[GobHvM_Player pickupItem:Count:]). */
    var onCredits: (Int) -> Unit = {}
    var onMineral: (Int) -> Unit = {}
    /** Called for every enemy destroyed. */
    var onEnemyKilled: (OMach) -> Unit = {}

    /** The CrResearch upgrade's value: Cr drops are multiplied by it (-[GobHvM_Enemy onCrash]). */
    var crResearch = 1f

    /** The centre of the screen, to make far sounds quieter. */
    var listenerY = -this.mapHalfLen + 400f * this.deviceScale

    // -[GobWorld processEnemyGen] state (TDifficultInfo)
    private var waveA = 0f
    private var waveB = 0f
    private var ramp = 0.3f + if (previousClears > 4) 0.7f else previousClears * 0.7f * 0.25f
    var difficulty = 0f
        private set
    private var difficultyTime = 0f
    private var enemyRegenTime = 0f

    private class SpawnInfo(var time: Float, val weight: Int, val name: String, val count: Int, val delay: Float)

    /** diffSpawn: the spawn entries of each difficulty tier (1 to 5), with cumulative weights. */
    private val diffSpawn = List(5) { mutableListOf<SpawnInfo>() }
    private val diffWeight = IntArray(5)

    init {
        this.openMap()
        this.createBases(baseHp)
    }

    // ---------------------------------------------------------------- stage setup

    /** -[GobWorld openMap:]: walls, map objects, and the enemy spawn tables. */
    private fun openMap() {
        val map = origData.stages[(this.stageIndex + 1).toString()]
        map?.walls?.forEach { this.readColBox(it) }
        // -[GobWorld readSpawner:]: positions are scaled by deviceScale
        map?.spawners?.forEach {
            this.addEnemyMach(it.name, it.x.toFloat() * this.deviceScale, it.y.toFloat() * this.deviceScale)
        }

        val rows = origData.spawnTable(this.stageIndex + 1)
        val names = sortedSetOf<String>()
        for (row in rows) {
            val name = row["MachName"]?.trim().orEmpty()
            if (name.isEmpty()) continue
            val dif = row["Dif"]?.trim()?.toIntOrNull() ?: 0
            val count = row["Cnt"]?.trim()?.toFloatOrNull()?.toInt() ?: 0
            val delay = row["Dly"]?.trim()?.toFloatOrNull() ?: 0f
            if (dif - 1 in 0..4) {
                val tier = dif - 1
                if (this.diffSpawn[tier].size < 32) {
                    this.diffWeight[tier] += row["Rte"]?.trim()?.toFloatOrNull()?.toInt() ?: 0
                    this.diffSpawn[tier].add(SpawnInfo(-1f, this.diffWeight[tier], name, count, delay))
                }
            } else {
                // any other "Dif" is a start time written as minutes * 100 + seconds
                val at = (dif / 100) * 60f + dif % 100
                this.addEnemySpawner(SpawnInfo(at, 0, name, count, delay))
            }
            names.add(name)
        }
        this.planWaves(names.toList())
    }

    /**
     * The end of -[GobWorld openMap:]: seven big waves at growing times, made of the stage's last (strongest)
     * enemy names, as many of each as a growing hit-point budget pays for.
     */
    private fun planWaves(names: List<String>) {
        if (names.isEmpty()) return
        val stage = this.stageIndex
        val kinds = min(4, names.size)
        val interval = max(5f, 60f - stage)
        val budgetBase = 2000 + stage * 10
        val firstGap = (7000 + stage * 10) - max(budgetBase, 5000)
        var budget = stage * firstGap + 6000
        val increment = if (budgetBase > 5000) 3000 else (budgetBase * 0.6f).toInt()
        var waveTime = 0f
        var gap = 90f
        var window = 30f
        repeat(7) {
            val share = (budget / kinds.toFloat()).toInt()
            waveTime += gap + ORandom.next01() * window
            gap += interval
            var left = budget
            var spend = 0
            for (index in names.size - 1 downTo names.size - kinds) {
                spend += share
                if (spend > left) spend = left
                val info = origData.machs[names[index]] ?: continue
                if (info.hp <= 0 || info.hp > spend) continue
                val count = spend / info.hp
                val delay = ORandom.next01() * 2f + 2f
                this.addEnemySpawner(SpawnInfo(waveTime + ORandom.next01() * 5f, 0, names[index], count, delay))
                left -= count * info.hp
                spend -= count * info.hp
            }
            window += 10f
            budget += increment
        }
    }

    /** -[GobWorld readColBox:]: a closed polygon of wall edges. */
    private fun readColBox(points: List<List<Float>>) {
        if (points.size < 2) return
        var prev: OColVector? = null
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            // +[QVector vector:Mul:] by deviceScale
            val edge = OColVector(
                Vec(a[0] * this.deviceScale, a[1] * this.deviceScale),
                Vec(b[0] * this.deviceScale, b[1] * this.deviceScale)
            )
            edge.setPrev(prev)
            this.registerWall(edge)
            prev = edge
        }
    }

    /**
     * -[GobWorld addColVector:] (v1.0.3, Thumb 0x18780).
     * Each cell is colUnitSize (128 * deviceScale) wide. Register an edge if either endpoint is in the cell
     * expanded by half a cell on each side, or if its collision test hits any of the four interior sample
     * points, with radius colUnitSize. The sample points are a = 32 * deviceScale and b = 3a along each axis:
     * (a, a), (b, a), (b, b) and (b, a) again — the original repeats (b, a) and never tests (a, b).
     * Preserve the original edge insertion order in every cell.
     */
    private fun registerWall(edge: OColVector) {
        val endX = edge.origin.x + edge.dir.x * edge.length
        val endY = edge.origin.y + edge.dir.y * edge.length
        val unit = this.colUnitSize
        val a = this.deviceScale * 32f
        val b = a * 3f
        for (cx in 0..3) {
            for (cy in 0..15) {
                val x = cx * unit + this.mapHalfLen * -0.25f
                val y = cy * unit - this.mapHalfLen
                fun contains(px: Float, py: Float): Boolean =
                    px >= x - unit * 0.5f && px <= x + unit * 1.5f &&
                    py >= y - unit * 0.5f && py <= y + unit * 1.5f
                val overlaps = contains(edge.origin.x, edge.origin.y) ||
                    contains(endX, endY) ||
                    edge.checkCollide(Vec(x + a, y + a), unit) != 0f ||
                    edge.checkCollide(Vec(x + b, y + a), unit) != 0f ||
                    edge.checkCollide(Vec(x + b, y + b), unit) != 0f ||
                    edge.checkCollide(Vec(x + b, y + a), unit) != 0f
                if (overlaps) this.collisionGrid[cy][cx].add(edge)
            }
        }
    }

    /** -[GobWorld getColListFromPos:] (Thumb 0x18708): truncate toward zero, then check the integer indices. */
    fun colListFromPos(pos: Vec): List<OColVector> {
        val cx = ((pos.x + this.mapHalfLen * 0.25f) / this.colUnitSize).toInt()
        val cy = ((pos.y + this.mapHalfLen) / this.colUnitSize).toInt()
        if (cx !in 0..3 || cy !in 0..15) return listOf()
        return this.collisionGrid[cy][cx]
    }

    /** -[GobWorld setStage:]: the enemy base at the top, the player's base at the bottom. */
    private fun createBases(baseHp: Int) {
        val enemyBase = this.addEnemyMach("E_Base", 0f, this.attackLineY)
        enemyBase.layer = 5
        enemyBase.machType = 3
        enemyBase.setDir(0f)
        enemyBase.isBase = true
        enemyBase.hp = this.stageIndex * 10000 + 40000
        enemyBase.hpMax = enemyBase.hp
        this.enemyBase = enemyBase

        val base = OPlayerMach(this)
        base.layer = 7
        base.pos.set(0f, this.deviceScale * 84f - this.mapHalfLen)
        base.machType = 3
        base.setDir(PI / 2f)
        base.isBase = true
        base.setParts("DummyParts", 0)
        base.setParts("Base%02d".format(this.baseDefenseLevel), 3)
        base.setParts("BaseWpn%02d".format(this.baseCannonLevel), 4)
        base.setParts("Base%02d_Rader".format(this.baseDefenseLevel), 7)
        base.hp = baseHp
        base.hpMax = baseHp
        this.players.add(base)
        this.playerBase = base
    }

    /** The base's cannons follow the BaseCannon upgrade bought during the battle. */
    fun changeBaseCannon(level: Int) {
        this.playerBase.setParts("BaseWpn%02d".format(level), 4)
    }

    /**
     * -[DlgUpgradeBase setUpgrade]: a BaseDefense upgrade sets the base's hit points and maximum both to the new
     * value (a full repair).
     */
    fun changeBaseHp(hpMax: Int) {
        if (hpMax == this.playerBase.hpMax) return
        this.playerBase.hpMax = hpMax
        this.playerBase.hp = hpMax
    }

    // ---------------------------------------------------------------- adding machines

    /** -[GobWorld addEnemyMach:X:Y:] */
    fun addEnemyMach(name: String, x: Float, y: Float): OEnemyMach {
        val mach = OEnemyMach(this)
        mach.layer = 1
        mach.makeMachFromName(name)
        mach.pos.set(x, y)
        mach.setDir(-PI / 2f)
        mach.machState = 0
        this.enemies.add(mach)
        return mach
    }

    /** -[GobWorld addPlayerMachWithName:X:Y:] (turrets, tankers, builder bots) */
    fun addPlayerMachWithName(name: String, x: Float, y: Float): OPlayerMach {
        val mach = OPlayerMach(this)
        mach.layer = 3
        mach.pos.set(x, y)
        mach.machState = 0
        this.players.add(mach)
        mach.makeMachFromName(name)
        mach.setDir(PI / 2f)
        return mach
    }

    /**
     * -[GobWorld addPlayerMachWithParts:X:Y:]: a walking unit from its build row (MachBuild_Parts):
     * hit points from the body item, step size from the foot item, radius from the Size column.
     */
    fun addPlayerMachWithParts(body: Map<String, String>, foot: Map<String, String>, weapon: Map<String, String>, size: Int, x: Float, y: Float): OPlayerMach {
        val mach = OPlayerMach(this)
        mach.layer = 3
        mach.pos.set(x, y)
        this.players.add(mach)
        mach.machState = 0
        val hp = body["Param1"]?.trim()?.toFloatOrNull()?.toInt() ?: 1
        mach.hpMax = hp
        mach.hp = hp
        mach.stepSize = (foot["Param1"]?.trim()?.toFloatOrNull() ?: 10f) * this.deviceScale
        mach.setParts("DummyParts", 0)
        mach.setParts(foot["strParam"]!!.trim(), 2)
        mach.setParts(body["strParam"]!!.trim(), 3)
        mach.setParts(weapon["strParam"]!!.trim(), 4)
        mach.setDir(PI / 2f)
        mach.radius = size.toFloat() * this.deviceScale
        return mach
    }

    fun spawnEnemy(name: String, x: Float, y: Float, spawner: OSpawner) {
        val mach = this.addEnemyMach(name, x, y)
        mach.spawner = spawner
    }

    private fun addEnemySpawner(info: SpawnInfo) {
        // -[GobEnemySpawner initWithSpawnInfo:]: tier entries send between half and all of their count
        var count = info.count
        if (info.time == -1f) count = (info.count * 0.5f + ORandom.next01() * info.count * 0.5f + 0.5f).toInt()
        if (count <= 0) count = 1
        val spawner = OSpawner(this, info.name, count, info.delay)
        spawner.startAt(this.time + info.time)
        this.spawners.add(spawner)
    }

    // ---------------------------------------------------------------- frame

    private var accumulator = 0f

    /** Runs as many 1/60 s frames as [delta] seconds hold. */
    fun update(delta: Float) {
        this.accumulator = min(this.accumulator + delta, 0.25f)
        while (this.accumulator >= 1f / 60f) {
            this.accumulator -= 1f / 60f
            this.tick()
        }
    }

    /** -[GobWorld tick] */
    fun tick() {
        if (this.outcome != null) return
        this.time += TICK
        this.topPlayerPos = -800f
        this.processGameRule()
        this.processEnemyGen()

        // the original's object order: map objects and enemies, players, bots, items, effects, then
        // everything added later (spawners, bullets, trails, air strikes)
        this.enemies.toList().forEach { it.tick() }
        this.players.toList().forEach { it.tick() }
        this.items.toList().forEach { it.tick() }
        this.particles.forEach { it.tick() }
        this.spawners.toList().forEach { it.tick() }
        this.bullets.toList().forEach { it.tick() }
        this.trails.toList().forEach { it.tick() }
        this.strikes.toList().forEach { it.tick() }

        this.enemies.removeAll { it.removed }
        this.players.removeAll { it.removed }
        this.items.removeAll { it.removed }
        this.spawners.removeAll { it.done }
        this.bullets.removeAll { it.removed }
        this.trails.removeAll { it.removed }
        this.strikes.removeAll { it.done }
    }

    // the game state the original keeps in a global (0x6c7c8): cells, the cell cap and the cells added per step
    /** Cells (a float, like the original's mineral). */
    var mineral = 0f
    /** The cell cap: CellStorage's Param times (1 + temporary cell upgrades) (-[GlobalInfo updateBaseUpgrade]). */
    var maxMineral = 0f
    /** Cells added every 0.08 s: CellResearch's Param. */
    var mineralInc = 0f
    private var mineralTime = 0f

    /**
     * -[GobWorld processGameRule]: every 0.08 s, while the cells are below the cap, add mineralInc (the original
     * does not clamp, so the last step can go a little over the cap).
     */
    private fun processGameRule() {
        if (this.time < this.mineralTime) return
        if (this.mineral < this.maxMineral) this.mineral += this.mineralInc
        this.mineralTime = this.time + 0.08f
    }

    /**
     * -[GobWorld processEnemyGen]: two slow random waves set a difficulty between 0 and 1; every 10 to 45
     * seconds (sooner when harder) a spawn entry of the matching tier is picked by its weight.
     */
    private fun processEnemyGen() {
        if (this.time > this.difficultyTime) {
            this.difficultyTime = this.time + 0.4f
            this.waveA += ORandom.next01() * (1.2f - this.difficulty) * 0.02f
            this.waveB += ORandom.next01() * (1.2f - this.difficulty) * 0.01f
            if (this.ramp < 1f) {
                this.ramp += ORandom.next01() * 0.002f
                if (this.ramp > 1f) this.ramp = 1f
            }
            val a = (1f - cos(this.waveA.toDouble()).toFloat()) * 0.5f
            val b = (1f - cos(this.waveB.toDouble()).toFloat()) * 0.5f
            this.difficulty = (a + b) * 0.5f * this.ramp
        }
        if (this.time <= this.enemyRegenTime) return
        var tier = (this.difficulty * 5f).toInt().coerceIn(0, 4)
        while (tier > 0 && this.diffSpawn[tier].isEmpty()) tier -= 1
        val pool = this.diffSpawn[tier]
        if (pool.isNotEmpty() && this.diffWeight[tier] > 0) {
            val roll = ORandom.next() % this.diffWeight[tier]
            pool.firstOrNull { roll < it.weight }?.let { this.addEnemySpawner(it) }
        }
        val easy = 1f - this.difficulty
        this.enemyRegenTime = this.time + ORandom.next01() * ((30f - 15f) * easy + 15f) + ((20f - 10f) * easy + 10f)
    }

    // ---------------------------------------------------------------- events

    /** -[GobWorld killEnemy:] */
    fun killEnemy(enemy: OMach) {
        if (enemy.isBase) this.outcome = Outcome.WON
        for (player in this.players) {
            if (player.target === enemy) {
                player.setTarget(null)
                player.moveToTarget = false
            }
        }
        this.killCount += 1
        this.onEnemyKilled(enemy)
    }

    /** -[GobWorld killPlayer:] */
    fun killPlayer(player: OMach) {
        if (player.isBase) this.outcome = Outcome.LOST
        for (enemy in this.enemies) {
            if (enemy.target === player) {
                enemy.setTarget(null)
                enemy.moveToTarget = false
            }
        }
        this.items.forEach { it.pickerDead(player) }
        this.deadCount += 1
    }

    fun addBullet(bullet: OBullet) {
        this.bullets.add(bullet)
    }

    /** -[GobWorld getFreeParticle] */
    fun freeParticle(): OParticle? {
        val particle = this.particles.firstOrNull { !it.show } ?: return null
        particle.reset()
        return particle
    }

    fun onCredits(count: Int) = this.onCredits.invoke(count)
    fun onMineral(count: Int) = this.onMineral.invoke(count)

    /**
     * The original plays every sound at full volume (SoundManager play:), except the hit sounds of
     * -[GobHvMach onDamage:From:] (see [hitSoundGain]).
     */
    @Suppress("UNUSED_PARAMETER")
    fun soundGain(pos: Vec): Float = 1f

    /**
     * -[GobHvMach onDamage:From:] plays its hit sound with SoundManager play:X:Y: at
     * (sqrt(pos.x - cam.x) / 10, sqrt(pos.y - cam.y) / 10), heard by a listener fixed at (0, 0)
     * (-[GameMain clearAllScreen]) with OpenAL's default inverse distance model (reference distance 1, rolloff 1)
     * and a maximum distance of 800 (-[GameMain start]): gain = 1 / clamp(distance, 1, 800). The camera's x is
     * 32 points on iPhone (0 on iPad); its y is the screen's centre ([listenerY]). The square roots of negative
     * differences are NaN in the original (a hit left of or below the camera); what Apple's OpenAL did with a NaN
     * position is not known, so such hits play at full volume here.
     */
    fun hitSoundGain(pos: Vec): Float {
        val camX = if (ODevice.isPad) 0.0 else 32.0
        val x = kotlin.math.sqrt((pos.x - camX)) / 10.0
        val y = kotlin.math.sqrt((pos.y - this.listenerY).toDouble()) / 10.0
        if (x.isNaN() || y.isNaN()) return 1f
        val d = kotlin.math.sqrt(x * x + y * y).coerceIn(1.0, 800.0)
        return (1.0 / d).toFloat()
    }

    /**
     * -[GobWorld setOrder:] with order 0, Formation: walking units within 120 pixels of the highest one regroup
     * below it (each one 0.8 as far below as it is now), and stop chasing targets.
     */
    fun setOrder(order: Int) {
        if (order != 0) return
        val top = this.topPlayerPos
        for (mach in this.players) {
            if (mach !is OPlayerMach || mach.hp < 1 || mach.machType != 0) continue
            if (top - mach.pos.y >= 120f) continue
            val y = top - 80f + (top - mach.pos.y) * -0.8f
            mach.moveToTarget = false
            mach.isOrder = true
            mach.setDestPos(mach.pos.x, y)
        }
    }
}
