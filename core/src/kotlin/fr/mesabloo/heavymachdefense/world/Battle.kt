package fr.mesabloo.heavymachdefense.world

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import fr.mesabloo.heavymachdefense.data.EnemyStats
import fr.mesabloo.heavymachdefense.data.MachineKind
import fr.mesabloo.heavymachdefense.data.MachineStats
import fr.mesabloo.heavymachdefense.data.SpawnEntry
import fr.mesabloo.heavymachdefense.data.WeaponStats
import fr.mesabloo.heavymachdefense.data.combatData
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.managers.assets.stageAssetsManager
import fr.mesabloo.heavymachdefense.ui.stage.Machine
import fr.mesabloo.heavymachdefense.ui.stage.Terrain
import fr.mesabloo.heavymachdefense.ui.stage.game.AllyBase
import fr.mesabloo.heavymachdefense.ui.stage.game.EnemyBase
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * The battle: machines, enemy tanks and both bases, who they shoot at and how they move.
 *
 * Coordinates are terrain pixels: the terrain is 512 x 2048, the ally base is at the bottom and the
 * enemy base at the top. The original game uses the same scale.
 *
 * Behaviour decided for now (the original's own rules are not decoded yet):
 * - every unit goes for the closest enemy it can find (enemy base included), and stops as soon as
 *   that target is within range of its weapon, then fires;
 * - the tanker has no weapon: it stops just in front of the closest ally, to take hits for it;
 * - the ally base's cannons aim at the closest enemy, and fire when it is within range;
 * - explosive weapons (those with a splash range) damage every enemy around the impact point;
 * - the spawn tier goes up once enough time has passed AND enough troops have been built;
 * - the enemy earns cells like the player (at a multiple of the player's rate) and pays for its tanks.
 */

enum class Team { ALLY, ENEMY }

private object BattleConstants {
    /** PLACEHOLDER: how fast bullets travel, in pixels per second (the original's bullet speed unit is not known yet). */
    const val PLACEHOLDER_BULLET_SPEED = 600f

    /** How close a unit without weapons (the tanker) gets to its target, in pixels. */
    const val CONTACT_DISTANCE = 4f

    const val ALLY_BASE_X = 256f
    const val ALLY_BASE_Y = 80f
    const val ENEMY_BASE_X = 256f
    const val ENEMY_BASE_Y = 1992f

    /** Height at which new machines appear, just in front of the ally base. */
    const val MACHINE_SPAWN_Y = 168f

    /** Horizontal offsets (from the middle of the terrain) cycled through for successive machines. */
    val MACHINE_SPAWN_LANES = floatArrayOf(0f, -48f, 48f, -96f, 96f)

    /** Height at which enemy tanks appear, just in front of the enemy base. */
    const val ENEMY_SPAWN_Y = 1880f

    /** Space between enemy tanks spawned together. */
    const val ENEMY_SPAWN_SPACING = 48f
    const val ENEMIES_PER_ROW = 8

    /** Spawn entries without a delay in the original tables would spawn every frame; wait at least this long. */
    const val MIN_SPAWN_DELAY = 1f

    // Spawn tier: tier N + 1 is reached once N * TIER_SECONDS seconds have passed AND N * TIER_TROOPS
    // troops have been built. (The original computes the tier differently; its formula is not decoded yet.)
    const val TIER_SECONDS = 60f
    const val TIER_TROOPS = 5
    const val MAX_TIER = 5

    /**
     * Cells an enemy costs per point of HP. The original's enemies have no cost; this prices them like
     * the player's machines, which give about 4 HP per cell (a rifle is 300 HP for 60 cells).
     */
    const val ENEMY_CELLS_PER_HP = 0.25f

    /** Space the tanker leaves between itself and the ally it protects, in pixels. */
    const val TANKER_GAP = 8f

    // Walk cycle, from the original game (-[GobHvMach setStepSize:] and processMove_Bipod):
    /** Each 1/60th of a second, the moving foot covers this fraction of what is left of its step. */
    const val STEP_EASING = 0.125f

    /** A step ends when the moving foot is this close to where it is going, in pixels. */
    const val STEP_SNAP = 0.5f

    /** The body sways sideways by this fraction of the moving foot's offset. */
    const val SWAY = 0.1f
}

abstract class Combatant(val team: Team, var x: Float, var y: Float, var maxHp: Float, val radius: Float) {
    var hp: Float = maxHp

    val alive: Boolean get() = this.hp > 0f

    abstract val actor: Actor

    open val isBase: Boolean = false

    abstract fun update(delta: Float, battle: Battle)

    fun distanceTo(other: Combatant): Float = hypot(other.x - this.x, other.y - this.y)

    /** Distance to the edge of [other], since bases are large. */
    fun reachTo(other: Combatant): Float = max(0f, this.distanceTo(other) - other.radius)

    fun angleTo(other: Combatant): Float = atan2(other.y - this.y, other.x - this.x) * MathUtils.radiansToDegrees

    /** Puts the actor's center on this combatant's position. */
    open fun syncActor() {
        this.actor.setPosition(this.x - this.actor.width / 2f, this.y - this.actor.height / 2f)
    }
}

/**
 * Fires a weapon in bursts: `shotCount` shots `shotDelay` seconds apart, then waits `reloadDelay` seconds.
 */
class WeaponState(val stats: WeaponStats) {
    private val shotsPerBurst = max(1, this.stats.shotCount)
    private var shotsLeft = this.shotsPerBurst
    private var cooldown = 0f

    fun inRange(from: Combatant, target: Combatant): Boolean = from.reachTo(target) <= this.stats.shotRange

    /** Advances the timers; returns `true` when a shot must be fired now. */
    fun update(delta: Float, canFire: Boolean): Boolean {
        this.cooldown -= delta
        if (this.cooldown > 0f) return false
        if (!canFire) {
            this.cooldown = 0f
            return false
        }

        this.shotsLeft -= 1
        if (this.shotsLeft <= 0) {
            this.shotsLeft = this.shotsPerBurst
            this.cooldown += this.stats.reloadDelay
        } else {
            this.cooldown += this.stats.shotDelay
        }
        return true
    }
}

/**
 * The original walk: one foot at a time eases towards the front, while the other stays planted.
 * The body moves forward by exactly as much as the moving foot does.
 */
class Walker(private val stepSize: Float) {
    var leftFootX = -this.stepSize / 2f
        private set
    var rightFootX = this.stepSize / 2f
        private set
    var leftMoving = true
        private set

    /** 0 at the start and end of a step, 1 in the middle. */
    var lift = 0f
        private set

    /** Sideways offset of the body. */
    var sway = 0f
        private set

    /** Moves the feet by one frame; returns how far the body moved forward. */
    fun update(delta: Float): Float {
        if (this.stepSize <= 0f) return 0f

        val front = this.stepSize / 2f
        val before = if (this.leftMoving) this.leftFootX else this.rightFootX
        val remaining = front - before
        val eased = 1f - (1f - BattleConstants.STEP_EASING).pow(delta * 60f)
        var after = before + remaining * eased
        if (front - after <= BattleConstants.STEP_SNAP) after = front

        val advance = after - before

        // the moving foot goes forward; the planted one stays in place, so it goes back relative to the body
        if (this.leftMoving) {
            this.leftFootX = after
            this.rightFootX -= advance
        } else {
            this.rightFootX = after
            this.leftFootX -= advance
        }

        val progress = ((after + front) / this.stepSize).coerceIn(0f, 1f)
        this.lift = sin(progress * MathUtils.PI)
        this.sway = after * BattleConstants.SWAY * (if (this.leftMoving) 1f else -1f)

        if (after >= front) {
            this.leftMoving = !this.leftMoving
        }

        return advance
    }
}

/** A machine built by the player that walks on two feet. */
class WalkingMachine(kind: MachineKind, level: Int, private val stats: MachineStats, x: Float, y: Float) :
    Combatant(Team.ALLY, x, y, stats.hp.toFloat(), stats.size) {
    override val actor = Machine(kind, level).also {
        it.setOrigin(it.width / 2f, it.height / 2f)
        it.rotation = 90f
        it.touchable = Touchable.disabled
    }

    private val weapon = this.stats.weapon?.let { WeaponState(it) }
    private val walker = Walker(this.stats.stepSize)

    override fun update(delta: Float, battle: Battle) {
        val target = battle.closestTarget(this) ?: return

        val inRange = this.weapon?.inRange(this, target) ?: (this.reachTo(target) <= BattleConstants.CONTACT_DISTANCE)
        val angle = this.angleTo(target)
        this.actor.rotation = angle

        if (!inRange) {
            val advance = this.walker.update(delta)
            this.x += cos(angle * MathUtils.degreesToRadians) * advance
            this.y += sin(angle * MathUtils.degreesToRadians) * advance
        }

        if (this.weapon != null && this.weapon.update(delta, inRange)) {
            battle.fire(this, target, this.weapon.stats, this.x, this.y)
        }

        this.actor.setWalkPose(
            this.walker.leftFootX,
            this.walker.rightFootX,
            if (inRange) 0f else this.walker.lift,
            this.walker.leftMoving,
            this.walker.sway
        )
    }
}

/**
 * A machine built by the player that drives and has no weapon (the tanker): it parks just in front of
 * the closest ally (towards the enemy base) to take the hits meant for it.
 */
class DrivingMachine(kind: MachineKind, level: Int, private val stats: MachineStats, x: Float, y: Float) :
    Combatant(Team.ALLY, x, y, stats.hp.toFloat(), stats.size) {
    override val actor = Machine(kind, level).also {
        it.setOrigin(it.width / 2f, it.height / 2f)
        it.rotation = 90f
        it.touchable = Touchable.disabled
    }

    override fun update(delta: Float, battle: Battle) {
        val ally = battle.closestAllyToProtect(this)

        val goalX = ally.x
        val goalY = ally.y + ally.radius + this.radius + BattleConstants.TANKER_GAP
        val dx = goalX - this.x
        val dy = goalY - this.y
        val distance = hypot(dx, dy)

        if (distance > BattleConstants.CONTACT_DISTANCE) {
            val step = min(distance, this.stats.speed * delta)
            this.x += dx / distance * step
            this.y += dy / distance * step
            this.actor.rotation = atan2(dy, dx) * MathUtils.radiansToDegrees
        } else {
            this.actor.rotation = 90f
        }
    }
}

/** An enemy tank: a body and a turret that turns towards its target. */
class EnemyTank(val stats: EnemyStats, x: Float, y: Float) :
    Combatant(Team.ENEMY, x, y, stats.hp.toFloat(), stats.radius) {
    private val turret: Image?

    override val actor = Group().also { group ->
        val sprite = this.stats.sprite.toString().padStart(2, '0')
        val body = Image(stageAssetsManager.unsafeRegion(StageAssetsManager.TANK_BODIES, sprite))
        group.addActor(body)
        group.setSize(body.width, body.height)
        group.setOrigin(body.width / 2f, body.height / 2f)
        group.rotation = -90f
        group.touchable = Touchable.disabled
    }

    private val weapons = this.stats.weapons.map { WeaponState(it) }

    init {
        // the turret's pivot is not known yet, so it turns around its middle, placed on the body's middle
        this.turret = stageAssetsManager.regionOrNull(
            StageAssetsManager.TANK_WEAPONS,
            this.stats.sprite.toString().padStart(2, '0')
        )?.let { region ->
            Image(region).also {
                it.setOrigin(it.width / 2f, it.height / 2f)
                it.setPosition(this.actor.width / 2f - it.width / 2f, this.actor.height / 2f - it.height / 2f)
                (this.actor as Group).addActor(it)
            }
        }
    }

    override fun update(delta: Float, battle: Battle) {
        val target = battle.closestTarget(this) ?: return
        val angle = this.angleTo(target)

        // the turret is a child of the body, so its rotation is relative to the body's
        this.turret?.rotation = angle - this.actor.rotation

        val primary = this.weapons.firstOrNull()
        val inRange = primary?.inRange(this, target) ?: (this.reachTo(target) <= BattleConstants.CONTACT_DISTANCE)

        if (!inRange) {
            this.actor.rotation = angle
            val step = this.stats.speed * delta
            this.x += cos(angle * MathUtils.degreesToRadians) * step
            this.y += sin(angle * MathUtils.degreesToRadians) * step
        }

        for (weapon in this.weapons) {
            if (weapon.update(delta, weapon.inRange(this, target))) {
                battle.fire(this, target, weapon.stats, this.x, this.y)
            }
        }
    }
}

class AllyBaseCombatant(override val actor: AllyBase, maxHp: Float, var weaponStats: WeaponStats) :
    Combatant(Team.ALLY, BattleConstants.ALLY_BASE_X, BattleConstants.ALLY_BASE_Y, maxHp, 64f) {
    override val isBase = true

    private var weapon = WeaponState(this.weaponStats)
    private var nextCannon = 0

    /** Called when the base cannon is upgraded during the battle. */
    fun changeWeapon(stats: WeaponStats) {
        if (stats != this.weaponStats) {
            this.weaponStats = stats
            this.weapon = WeaponState(stats)
        }
    }

    /** Called when the base defense is upgraded during the battle: keeps the same share of HP. */
    fun changeMaxHp(newMaxHp: Float) {
        if (newMaxHp != this.maxHp) {
            this.hp = this.hp / this.maxHp * newMaxHp
            this.maxHp = newMaxHp
        }
    }

    // the base's actor is placed by the physics world
    override fun syncActor() {}

    override fun update(delta: Float, battle: Battle) {
        val target = battle.closestTarget(this) ?: return

        val pivots = this.actor.weaponPivots()
        val (pivotX, pivotY) = pivots[this.nextCannon % pivots.size]
        val fromX = this.actor.x + pivotX
        val fromY = this.actor.y + pivotY

        this.actor.aimWeapons(atan2(target.y - fromY, target.x - fromX) * MathUtils.radiansToDegrees)

        if (this.weapon.update(delta, this.weapon.inRange(this, target))) {
            battle.fire(this, target, this.weaponStats, fromX, fromY)
            this.nextCannon += 1
        }
    }
}

class EnemyBaseCombatant(override val actor: EnemyBase, maxHp: Float) :
    Combatant(Team.ENEMY, BattleConstants.ENEMY_BASE_X, BattleConstants.ENEMY_BASE_Y, maxHp, 64f) {
    override val isBase = true

    // the base's actor is placed by the physics world
    override fun syncActor() {}

    // the enemy base has no weapons of its own yet
    override fun update(delta: Float, battle: Battle) {}
}

private class Bullet(
    val team: Team,
    val target: Combatant,
    var x: Float,
    var y: Float,
    val damage: Float,
    val splashRange: Float,
    region: TextureRegion,
) {
    val actor = Image(region).also {
        it.setOrigin(it.width / 2f, it.height / 2f)
        it.touchable = Touchable.disabled
    }

    var done = false
        private set

    /** Moves the bullet; returns `true` on the frame it hits. */
    fun update(delta: Float): Boolean {
        val dx = this.target.x - this.x
        val dy = this.target.y - this.y
        val distance = hypot(dx, dy)
        val step = BattleConstants.PLACEHOLDER_BULLET_SPEED * delta

        if (distance <= step || distance <= this.target.radius / 2f) {
            this.x = this.target.x
            this.y = this.target.y
            this.done = true
            this.actor.remove()
            return true
        }

        this.x += dx / distance * step
        this.y += dy / distance * step
        this.actor.rotation = atan2(dy, dx) * MathUtils.radiansToDegrees
        this.actor.setPosition(this.x - this.actor.width / 2f, this.y - this.actor.height / 2f)
        return false
    }
}

/**
 * Picks enemy groups from the stage's spawn list, the same way as the original: an entry of the current
 * tier is chosen at random (weighted by its `weight`), `count` enemies appear, and the next pick comes
 * `delay` seconds later.
 *
 * Unlike the original, the enemy has a budget: it earns `income` cells per second, and a picked group
 * only appears once the enemy can pay for it.
 */
private class SpawnDirector(private val entries: List<SpawnEntry>, private val income: Float, startingBudget: Float) {
    private var timer = 0f
    private var pending: SpawnEntry? = null

    var budget = startingBudget
        private set

    fun update(delta: Float, battle: Battle, tier: Int) {
        this.budget += this.income * delta

        this.timer -= delta
        if (this.timer > 0f) return

        val entry = this.pending ?: this.pick(tier) ?: run {
            this.timer = BattleConstants.MIN_SPAWN_DELAY
            return
        }
        this.pending = entry

        val cost = entry.count * costOf(entry.enemy)
        if (this.budget < cost) return

        this.budget -= cost
        this.pending = null
        battle.spawnEnemies(entry.enemy, entry.count)
        this.timer = max(entry.delay, BattleConstants.MIN_SPAWN_DELAY)
    }

    private fun pick(tier: Int): SpawnEntry? {
        val pool = this.entries.filter { it.tier == tier && it.weight > 0f && it.enemy in combatData.enemies }
        if (pool.isEmpty()) return null

        var roll = MathUtils.random(pool.sumOf { it.weight.toDouble() }.toFloat())
        return pool.firstOrNull { roll -= it.weight; roll <= 0f } ?: pool.last()
    }

    private fun costOf(enemy: String): Float =
        (combatData.enemies[enemy]?.hp ?: 0) * BattleConstants.ENEMY_CELLS_PER_HP
}

class Battle(
    private val terrain: Terrain,
    stage: Int,
    allyBaseActor: AllyBase,
    enemyBaseActor: EnemyBase,
    allyBaseHp: Float,
    allyBaseWeapon: WeaponStats,
    /** Cells the enemy earns per second. */
    enemyIncome: Float,
    /** Cells the enemy has at the start. */
    enemyStartingCells: Float,
) {
    enum class Outcome { WON, LOST }

    val allyBase = AllyBaseCombatant(allyBaseActor, allyBaseHp, allyBaseWeapon)
    val enemyBase = EnemyBaseCombatant(enemyBaseActor, combatData.bases.enemyHp.toFloat())

    var outcome: Outcome? = null
        private set

    /** Seconds of battle so far (pauses not included). */
    var playTime = 0f
        private set
    var troopsBuilt = 0
        private set
    var killCount = 0
        private set
    var deadCount = 0
        private set

    /** Called with each enemy destroyed, to give its rewards. */
    var onEnemyKilled: ((EnemyStats) -> Unit)? = null

    val tier: Int
        get() {
            var tier = 1
            while (tier < BattleConstants.MAX_TIER
                && this.playTime >= tier * BattleConstants.TIER_SECONDS
                && this.troopsBuilt >= tier * BattleConstants.TIER_TROOPS
            ) tier += 1
            return tier
        }

    private val combatants = mutableListOf<Combatant>(this.allyBase, this.enemyBase)
    private val newcomers = mutableListOf<Combatant>()
    private val bullets = mutableListOf<Bullet>()
    private val spawner = SpawnDirector(combatData.spawns[stage.toString()] ?: listOf(), enemyIncome, enemyStartingCells)
    private var nextLane = 0

    /** Returns the closest living combatant of the other team, or `null` if there is none. */
    fun closestTarget(from: Combatant): Combatant? =
        this.combatants
            .filter { it.team != from.team && it.alive }
            .minByOrNull { from.distanceTo(it) }

    /**
     * The ally a tanker should protect: the closest living ally that is neither a tanker nor a base,
     * or the ally base when there is none.
     */
    fun closestAllyToProtect(from: Combatant): Combatant =
        this.combatants
            .filter { it.team == from.team && it.alive && !it.isBase && it !is DrivingMachine }
            .minByOrNull { from.distanceTo(it) }
            ?: this.allyBase

    fun spawnMachine(kind: MachineKind, level: Int) {
        this.troopsBuilt += 1

        val stats = combatData.machine(kind, level)
        val x = 256f + BattleConstants.MACHINE_SPAWN_LANES[this.nextLane]
        this.nextLane = (this.nextLane + 1) % BattleConstants.MACHINE_SPAWN_LANES.size

        val machine =
            if (stats.weapon == null && stats.stepSize <= 0f) DrivingMachine(kind, level, stats, x, BattleConstants.MACHINE_SPAWN_Y)
            else WalkingMachine(kind, level, stats, x, BattleConstants.MACHINE_SPAWN_Y)
        this.add(machine)
    }

    fun spawnEnemies(name: String, count: Int) {
        val stats = combatData.enemies[name] ?: return
        for (i in 0 until count) {
            val row = i / BattleConstants.ENEMIES_PER_ROW
            val column = i % BattleConstants.ENEMIES_PER_ROW
            val inRow = min(count - row * BattleConstants.ENEMIES_PER_ROW, BattleConstants.ENEMIES_PER_ROW)
            val x = 256f + (column - (inRow - 1) / 2f) * BattleConstants.ENEMY_SPAWN_SPACING
            val y = BattleConstants.ENEMY_SPAWN_Y + row * BattleConstants.ENEMY_SPAWN_SPACING
            this.add(EnemyTank(stats, x, y))
        }
        Gdx.app.debug(this.javaClass.simpleName, "Spawned $count x $name")
    }

    fun fire(from: Combatant, target: Combatant, weapon: WeaponStats, fromX: Float, fromY: Float) {
        val atlas = if (from.team == Team.ALLY) StageAssetsManager.ALLY_BULLETS else StageAssetsManager.ENEMY_BULLETS
        val region = stageAssetsManager.regionOrNull(atlas, "01") ?: return
        val bullet = Bullet(from.team, target, fromX, fromY, weapon.damage, weapon.splashRange, region)
        this.bullets.add(bullet)
        this.terrain.addActor(bullet.actor)
    }

    private fun add(combatant: Combatant) {
        combatant.syncActor()
        this.newcomers.add(combatant)
        this.terrain.addActor(combatant.actor)
    }

    private fun hit(bullet: Bullet) {
        if (bullet.splashRange <= 0f) {
            if (bullet.target.alive) bullet.target.hp -= bullet.damage
            return
        }

        // explosions hurt every enemy whose edge is within the splash range of the impact point
        for (combatant in this.combatants) {
            if (combatant.team != bullet.team && combatant.alive
                && hypot(combatant.x - bullet.x, combatant.y - bullet.y) - combatant.radius <= bullet.splashRange
            ) {
                combatant.hp -= bullet.damage
            }
        }
    }

    fun update(delta: Float) {
        if (this.outcome != null) return

        this.playTime += delta
        this.spawner.update(delta, this, this.tier)

        this.combatants.addAll(this.newcomers)
        this.newcomers.clear()

        for (combatant in this.combatants) {
            if (combatant.alive) {
                combatant.update(delta, this)
                combatant.syncActor()
            }
        }

        for (bullet in this.bullets) {
            if (bullet.update(delta)) this.hit(bullet)
        }
        this.bullets.removeAll { it.done }

        // remove the dead (bases stay, to end the battle)
        val dead = this.combatants.filter { !it.alive && !it.isBase }
        for (combatant in dead) {
            combatant.actor.remove()
            if (combatant is EnemyTank) {
                this.killCount += 1
                this.onEnemyKilled?.invoke(combatant.stats)
            } else if (combatant.team == Team.ALLY) {
                this.deadCount += 1
            }
        }
        this.combatants.removeAll(dead)

        if (!this.enemyBase.alive) {
            this.outcome = Outcome.WON
            Gdx.app.log(this.javaClass.simpleName, "The enemy base is destroyed: stage won")
        } else if (!this.allyBase.alive) {
            this.outcome = Outcome.LOST
            Gdx.app.log(this.javaClass.simpleName, "The ally base is destroyed: stage lost")
        }
    }
}
