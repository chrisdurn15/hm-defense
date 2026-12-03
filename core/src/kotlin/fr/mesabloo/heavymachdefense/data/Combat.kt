package fr.mesabloo.heavymachdefense.data

import com.badlogic.gdx.Gdx
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/*
 * Battle stats extracted from the original game (see `core/assets/reverse/README.md`).
 * Loaded from `data/combat.json`.
 */

@Serializable
data class WeaponStats(
    val name: String,
    val type: String,
    /** Damage dealt by each shot. */
    val damage: Float,
    /** Radius of the explosion around the impact point, in pixels (not used yet). */
    val splashRange: Float,
    /** How far the weapon can shoot, in pixels. */
    val shotRange: Float,
    /** Shots fired in one burst. */
    val shotCount: Int,
    /** Seconds between two shots of a burst. */
    val shotDelay: Float,
    /** Seconds between two bursts. */
    val reloadDelay: Float,
    val bulletSpeed: Float,
    /** Aiming spread (not used yet). */
    val aimRate: Float,
)

@Serializable
data class MachineStats(
    val level: Int,
    val hp: Int,
    /** Length of one step in pixels, for walking machines. */
    val stepSize: Float = 0f,
    /** Index of the foot sprite in `gfx/models/machines/feet.atlas`, for walking machines (0 if none). */
    val footSprite: Int = 0,
    /** Driving speed in pixels per second, for vehicles (the tanker). */
    val speed: Float = 0f,
    val size: Float,
    /** Cr needed to upgrade from this level to the next (0 at the last level). */
    val upgradeCost: Long = 0L,
    val weapon: WeaponStats? = null,
)

@Serializable
data class EnemyStats(
    val hp: Int,
    /** Pixels per second. */
    val speed: Float,
    val radius: Float,
    val exp: Int,
    val coinChance: Int,
    val coin: Int,
    /** Index of the sprites in the tank atlases. */
    val sprite: Int,
    val weapons: List<WeaponStats>,
)

@Serializable
data class SpawnEntry(
    /** Difficulty tier this entry belongs to. */
    val tier: Int,
    val enemy: String,
    /** Relative chance of this entry being picked among the entries of its tier. */
    val weight: Float,
    /** Number of enemies spawned at once. */
    val count: Int,
    /** Seconds to wait before the next pick. */
    val delay: Float,
)

@Serializable
data class BaseStats(
    /** Ally base HP for each base defense upgrade level. */
    val allyHp: List<Int>,
    /** Ally base cannon for each base cannon upgrade level. */
    val allyWeapons: List<WeaponStats>,
    val enemyHp: Int,
)

@Serializable
data class CombatData(
    val machines: Map<MachineKind, List<MachineStats>>,
    val enemies: Map<String, EnemyStats>,
    /** Spawn entries for each stage number. */
    val spawns: Map<String, List<SpawnEntry>>,
    val bases: BaseStats,
    /** Machines that can be won by clearing a stage for the first time, with their relative chances. */
    val newMachines: Map<MachineKind, Float> = mapOf(),
) {
    fun machine(kind: MachineKind, level: Int): MachineStats =
        this.machines.getValue(kind)[level.coerceIn(1, 10) - 1]
}

val combatData: CombatData by lazy {
    Json { ignoreUnknownKeys = true }.decodeFromString(Gdx.files.internal("data/combat.json").readString())
}
