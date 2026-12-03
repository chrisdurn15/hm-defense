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
import fr.mesabloo.heavymachdefense.data.SpecialKind
import fr.mesabloo.heavymachdefense.data.SpecialStats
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
 * - explosive weapons (those with a splash range) damage every enemy around the impact point.
 *
 * Enemy spawning follows the original exactly (see SpawnDirector).
 */

enum class Team { ALLY, ENEMY }

private object BattleConstants {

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

    /** Seconds left during which this combatant cannot move or shoot (EMP). */
    var paralysed: Float = 0f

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

/**
 * A shot in flight, moving like the original's (GobBullet): it flies at `bulletSpeed / 0.0166` pixels per
 * frame, give or take 10%, towards where its target was when it was fired. Missiles start at 5% of that
 * speed, gain 5% more every frame, and keep following their target.
 */
private class Bullet(
    val team: Team,
    val target: Combatant?,
    var x: Float,
    var y: Float,
    var destX: Float,
    var destY: Float,
    val weapon: WeaponStats,
    private val terrain: Group,
) {
    private companion object {
        const val MISSILE_START = 0.05f

        /** Seconds between two puffs of a missile's smoke trail or a shell's flame. */
        const val TRAIL_INTERVAL = 0.03f

        /** Shots without a bullet sprite (guns) are drawn as a short tracer of this length. */
        const val TRACER_LENGTH = 24f
        const val TRACER_WIDTH = 2f
    }

    private val fullSpeed = this.weapon.bulletPixelsPerSecond * MathUtils.random(0.9f, 1.1f)
    private var speed = if (this.weapon.isMissile) this.fullSpeed * MISSILE_START else this.fullSpeed

    private val trail: TextureRegion? =
        if (this.weapon.effectType == "Trail" || this.weapon.effectType == "Flame") {
            this.weapon.effectTile?.let { ProjectileSprites.texture(it) }?.let { TextureRegion(it) }
        } else {
            null
        }
    private var trailTimer = 0f

    val actor: Image? = (ProjectileSprites.bullet(this.weapon.bulletTile)?.let { Image(it) }
        ?: ProjectileSprites.texture("Efx_BulletTrail")?.let {
            Image(TextureRegion(it)).also { tracer -> tracer.setSize(TRACER_LENGTH, TRACER_WIDTH) }
        })?.also {
        it.setOrigin(it.width / 2f, it.height / 2f)
        it.touchable = Touchable.disabled
    }

    var done = false
        private set

    /** Moves the bullet; returns `true` on the frame it lands. */
    fun update(delta: Float): Boolean {
        if (this.weapon.isMissile) {
            this.target?.takeIf { it.alive }?.let {
                this.destX = it.x
                this.destY = it.y
            }
            this.speed = min(this.fullSpeed, this.speed + this.fullSpeed * MISSILE_START * 60f * delta)
        }

        val dx = this.destX - this.x
        val dy = this.destY - this.y
        val distance = hypot(dx, dy)
        val step = this.speed * delta

        if (distance <= step) {
            this.x = this.destX
            this.y = this.destY
            this.done = true
            this.actor?.remove()
            return true
        }

        this.x += dx / distance * step
        this.y += dy / distance * step
        val angle = atan2(dy, dx) * MathUtils.radiansToDegrees

        this.actor?.let {
            it.rotation = angle
            it.setPosition(this.x - it.width / 2f, this.y - it.height / 2f)
        }

        if (this.trail != null) {
            this.trailTimer -= delta
            if (this.trailTimer <= 0f) {
                this.trailTimer = TRAIL_INTERVAL
                this.terrain.addActor(TrailPuff(this.trail, this.x, this.y, angle))
            }
        }

        return false
    }
}

/**
 * One entry of the spawn list being played out (the original's GobEnemySpawner): it sends its `count`
 * enemies one at a time, each at a random place along the top of the map, waiting between 50% and 100%
 * of `delay` seconds between two of them.
 */
private class Spawner(private val entry: SpawnEntry) {
    private companion object {
        /** Enemies appear up to this far left or right of the middle of the map, in pixels. */
        const val HALF_WIDTH = 220f
    }

    private var timer = 0f
    private var sent = 0

    val done: Boolean get() = this.sent >= this.entry.count

    fun update(delta: Float, battle: Battle) {
        if (this.done) return

        this.timer -= delta
        if (this.timer > 0f) return

        battle.spawnEnemy(this.entry.enemy, 256f + MathUtils.random(-HALF_WIDTH, HALF_WIDTH))
        this.sent += 1
        this.timer = this.entry.delay * 0.5f + MathUtils.random() * this.entry.delay * 0.5f
    }
}

/**
 * The original game's enemy spawning, decoded from the app:
 *
 * - A hidden difficulty, between 0 and 1, is updated every 0.4 seconds. It is a "ramp" (which creeps up
 *   at random from its starting value to 1, in about 6 minutes) times the average of two slow waves that
 *   rise and fall at random speeds, so the pressure comes and goes instead of only growing.
 *   The ramp starts at 0.3, plus 0.175 for every previous clear of the stage (1.0 after 4 clears).
 * - Every so often a new spawner starts: its entry is picked at random (weighted by `weight`) among the
 *   entries of the tier matching the current difficulty. Spawners run side by side.
 * - The wait until the next spawner is 10 to 20 seconds plus a random 0 to 15-30 seconds, shorter
 *   the higher the difficulty.
 */
private class SpawnDirector(private val entries: List<SpawnEntry>, previousClears: Int) {
    private companion object {
        const val UPDATE_INTERVAL = 0.4f

        const val WAVE_A_SPEED = 0.02f
        const val WAVE_B_SPEED = 0.01f
        const val WAVE_LIMIT = 1.2f

        const val RAMP_START = 0.3f
        const val RAMP_PER_CLEAR = 0.175f
        const val RAMP_MAX_BONUS = 0.7f
        const val RAMP_SPEED = 0.002f

        const val HARD_BASE_WAIT = 10f
        const val EASY_BASE_WAIT = 20f
        const val HARD_RANDOM_WAIT = 15f
        const val EASY_RANDOM_WAIT = 30f

        const val TIERS = 5
    }

    private var waveA = 0f
    private var waveB = 0f
    private var ramp = RAMP_START + if (previousClears > 4) RAMP_MAX_BONUS else previousClears * RAMP_PER_CLEAR

    /** Between 0 (calm) and 1 (hardest). */
    var difficulty = 0f
        private set

    private var updateTimer = 0f
    private var nextSpawner = 0f
    private val spawners = mutableListOf<Spawner>()

    fun update(delta: Float, battle: Battle) {
        this.updateTimer -= delta
        while (this.updateTimer <= 0f) {
            this.updateTimer += UPDATE_INTERVAL
            this.updateDifficulty()
        }

        this.nextSpawner -= delta
        if (this.nextSpawner <= 0f) {
            this.pick()?.let { this.spawners.add(Spawner(it)) }

            val easiness = 1f - this.difficulty
            this.nextSpawner = HARD_BASE_WAIT + (EASY_BASE_WAIT - HARD_BASE_WAIT) * easiness +
                    MathUtils.random() * (HARD_RANDOM_WAIT + (EASY_RANDOM_WAIT - HARD_RANDOM_WAIT) * easiness)
        }

        this.spawners.forEach { it.update(delta, battle) }
        this.spawners.removeAll { it.done }
    }

    private fun updateDifficulty() {
        this.waveA += MathUtils.random() * (WAVE_LIMIT - this.difficulty) * WAVE_A_SPEED
        this.waveB += MathUtils.random() * (WAVE_LIMIT - this.difficulty) * WAVE_B_SPEED
        if (this.ramp < 1f) {
            this.ramp = min(1f, this.ramp + MathUtils.random() * RAMP_SPEED)
        }
        this.difficulty = this.ramp * ((1f - cos(this.waveA)) / 2f + (1f - cos(this.waveB)) / 2f) / 2f
    }

    private fun pick(): SpawnEntry? {
        val usable = this.entries.filter { it.weight > 0f && it.count > 0 && it.enemy in combatData.enemies }

        // the tier matching the difficulty, or the closest lower tier that has entries
        var tier = (this.difficulty * TIERS).toInt().coerceIn(0, TIERS - 1) + 1
        var pool = usable.filter { it.tier == tier }
        while (pool.isEmpty() && tier > 1) {
            tier -= 1
            pool = usable.filter { it.tier == tier }
        }
        if (pool.isEmpty()) pool = usable
        if (pool.isEmpty()) return null

        var roll = MathUtils.random(pool.sumOf { it.weight.toDouble() }.toFloat())
        return pool.firstOrNull { roll -= it.weight; roll <= 0f } ?: pool.last()
    }
}

/**
 * A special attack on its way, like the original's (GobAirStrike): a plane flies in from 1200 pixels away,
 * reaching the target after the attack's delay, and releases its `shotCount` bombs or missiles within
 * 0.3 seconds, each landing at a random spot around the target (spread by the weapon's aim rate).
 * Crossfire missiles are fired from the base's cannons instead of a plane.
 */
private class Strike(
    private val kind: SpecialKind,
    private val stats: SpecialStats,
    private val targetX: Float,
    private val targetY: Float,
    private val battle: Battle,
    private val terrain: Group,
) {
    private companion object {
        const val PLANE_DISTANCE = 1200f
        const val RELEASE_WINDOW = 0.3f

        /** PLACEHOLDER: how far from the target a shot can land, in pixels, for an aim rate of 1. */
        const val SCATTER = 60f
    }

    private val weapon = this.stats.weapon
    private val shots = max(1, this.weapon.shotCount)
    private val delay = max(this.stats.delay, 0.1f)
    private val planeSpeed = PLANE_DISTANCE / this.delay

    private val plane: Image? = if (this.kind == SpecialKind.CROSSFIRE_MISSILE) {
        null
    } else {
        Image(stageAssetsManager.get(StageAssetsManager.ALLY_PLANE)).also {
            it.setOrigin(it.width / 2f, it.height / 2f)
            it.rotation = 90f
            it.touchable = Touchable.disabled
            this.terrain.addActor(it)
        }
    }

    private var time = 0f
    private var released = 0

    var done = false
        private set

    fun update(delta: Float) {
        this.time += delta

        val planeY = this.targetY - PLANE_DISTANCE + this.planeSpeed * this.time
        this.plane?.let { it.setPosition(this.targetX - it.width / 2f, planeY - it.height / 2f) }

        while (this.released < this.shots && this.time >= this.delay + RELEASE_WINDOW * this.released / this.shots) {
            this.release()
            this.released += 1
        }

        if (this.released >= this.shots && planeY > this.targetY + PLANE_DISTANCE) {
            this.plane?.remove()
            this.done = true
        }
    }

    private fun release() {
        val angle = MathUtils.random(MathUtils.PI2)
        val distance = MathUtils.random() * SCATTER * this.weapon.aimRate
        val toX = this.targetX + cos(angle) * distance
        val toY = this.targetY + sin(angle) * distance

        if (this.kind == SpecialKind.CROSSFIRE_MISSILE) {
            val base = this.battle.allyBase
            val pivots = base.actor.weaponPivots()
            val (pivotX, pivotY) = pivots[this.released % pivots.size]
            this.battle.fireAt(Team.ALLY, this.weapon, base.actor.x + pivotX, base.actor.y + pivotY, toX, toY, null)
        } else {
            // bombs fall from the plane, which is right over the target by now
            val planeY = this.targetY - PLANE_DISTANCE + this.planeSpeed * this.time
            this.battle.fireAt(Team.ALLY, this.weapon, this.targetX, planeY, toX, toY, null)
        }
    }
}

/** Effect types drawn as a beam from the shooter to the impact. */
private val BEAM_EFFECTS = setOf("Rail", "Shotgun", "Ion", "Laser")

/** How far from its target's edge a shot without area damage can land and still hit, in pixels. */
private const val HIT_TOLERANCE = 8f

class Battle(
    private val terrain: Terrain,
    stage: Int,
    allyBaseActor: AllyBase,
    enemyBaseActor: EnemyBase,
    allyBaseHp: Float,
    allyBaseWeapon: WeaponStats,
    /** How many times the player has cleared this stage before (later clears start harder). */
    previousClears: Int,
) {
    enum class Outcome { WON, LOST }

    val allyBase = AllyBaseCombatant(allyBaseActor, allyBaseHp, allyBaseWeapon)
    val enemyBase = EnemyBaseCombatant(enemyBaseActor, combatData.bases.enemyHp.toFloat())

    var outcome: Outcome? = null
        private set

    /** Seconds of battle so far (pauses not included). */
    var playTime = 0f
        private set
    var killCount = 0
        private set
    var deadCount = 0
        private set

    /** Called with each enemy destroyed, to give its rewards. */
    var onEnemyKilled: ((EnemyStats) -> Unit)? = null

    private val combatants = mutableListOf<Combatant>(this.allyBase, this.enemyBase)
    private val newcomers = mutableListOf<Combatant>()
    private val bullets = mutableListOf<Bullet>()
    private val strikes = mutableListOf<Strike>()

    /** Calls in a special attack at [level] on a point of the map. */
    fun launchSpecial(kind: SpecialKind, level: Int, x: Float, y: Float) {
        this.strikes.add(Strike(kind, combatData.special(kind, level), x, y, this, this.terrain))
    }

    private val spawner = SpawnDirector(combatData.spawns[stage.toString()] ?: listOf(), previousClears)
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

        val stats = combatData.machine(kind, level)
        val x = 256f + BattleConstants.MACHINE_SPAWN_LANES[this.nextLane]
        this.nextLane = (this.nextLane + 1) % BattleConstants.MACHINE_SPAWN_LANES.size

        val machine =
            if (stats.weapon == null && stats.stepSize <= 0f) DrivingMachine(kind, level, stats, x, BattleConstants.MACHINE_SPAWN_Y)
            else WalkingMachine(kind, level, stats, x, BattleConstants.MACHINE_SPAWN_Y)
        this.add(machine)
    }

    fun spawnEnemy(name: String, x: Float) {
        val stats = combatData.enemies[name] ?: return
        this.add(EnemyTank(stats, x, BattleConstants.ENEMY_SPAWN_Y))
    }

    fun fire(from: Combatant, target: Combatant, weapon: WeaponStats, fromX: Float, fromY: Float) {
        this.fireAt(from.team, weapon, fromX, fromY, target.x, target.y, target)
    }

    /**
     * Fires one shot of [weapon] from a point to another; [target], if any, is who it is aimed at
     * (missiles follow it, and shots without area damage only hurt it).
     */
    fun fireAt(team: Team, weapon: WeaponStats, fromX: Float, fromY: Float, toX: Float, toY: Float, target: Combatant?) {
        val bullet = Bullet(team, target, fromX, fromY, toX, toY, weapon, this.terrain)
        this.bullets.add(bullet)
        bullet.actor?.let {
            it.setPosition(fromX - it.width / 2f, fromY - it.height / 2f)
            this.terrain.addActor(it)
        }

        // rail guns, shotguns, ion guns and lasers draw a beam to where they hit
        if (weapon.effectType in BEAM_EFFECTS) {
            weapon.effectTile?.let { ProjectileSprites.texture(it) }?.let {
                val thickness = if (weapon.effectType == "Shotgun") 2f else min(it.height.toFloat(), 12f)
                this.terrain.addActor(Beam(TextureRegion(it), fromX, fromY, toX, toY, thickness))
            }
        }
    }

    private fun add(combatant: Combatant) {
        combatant.syncActor()
        this.newcomers.add(combatant)
        this.terrain.addActor(combatant.actor)
    }

    private fun hit(bullet: Bullet) {
        val weapon = bullet.weapon

        ProjectileSprites.animation(weapon.explodeEffect)?.let {
            this.terrain.addActor(EffectAnimation(it, bullet.x, bullet.y, weapon.explodeScale))
        }

        val victims = if (weapon.splashRange > 0f) {
            // explosions hurt every enemy whose edge is within the splash range of the impact point
            this.combatants.filter {
                it.team != bullet.team && it.alive
                        && hypot(it.x - bullet.x, it.y - bullet.y) - it.radius <= weapon.splashRange
            }
        } else {
            // other shots only hurt what they were aimed at, if it is still where they land
            listOfNotNull(bullet.target?.takeIf {
                it.alive && hypot(it.x - bullet.x, it.y - bullet.y) <= it.radius + HIT_TOLERANCE
            })
        }

        for (victim in victims) {
            victim.hp -= weapon.damage
            if (weapon.type == "EMP") {
                victim.paralysed = max(victim.paralysed, weapon.special1)
            }
        }
    }

    fun update(delta: Float) {
        if (this.outcome != null) return

        this.playTime += delta
        this.spawner.update(delta, this)

        this.combatants.addAll(this.newcomers)
        this.newcomers.clear()

        for (combatant in this.combatants) {
            if (combatant.alive) {
                if (combatant.paralysed > 0f) {
                    combatant.paralysed -= delta
                } else {
                    combatant.update(delta, this)
                }
                combatant.syncActor()
            }
        }

        this.strikes.forEach { it.update(delta) }
        this.strikes.removeAll { it.done }

        for (bullet in this.bullets.toList()) {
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
