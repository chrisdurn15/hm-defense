package fr.mesabloo.heavymachdefense.orig

import com.badlogic.gdx.Gdx
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/*
 * The original game's data, as `core/assets/reverse/build_orig_data.py` extracts it into `data/orig/orig.json`.
 * Field names follow the original's (see that script for where each one comes from).
 */

@Serializable
data class PartsInfo(
    /** 0 body, 2 foot, 4 weapon, 7 spinning part (radar, propeller): -[GobMachParts setPartsInfo:]. */
    val type: Int,
    val tileCnt: Int,
    /** Socket 0 is the part's pivot; the others are where children attach. Offsets from the image centre, y up. */
    val sockets: List<List<Float>>,
    /** The image (without `.png`), or null for invisible parts (DummyParts, DummyWeapon). */
    val image: String? = null,
    /** The cell of [image] to draw, and how many columns and rows that image has. */
    val cell: Int = 0,
    val split: List<Int> = listOf(1, 1),
) {
    fun socket(index: Int): FloatArray? = this.sockets.getOrNull(index)?.let { floatArrayOf(it[0], it[1]) }
}

@Serializable
data class MachTreeNode(val part: String, val socket: Int, val flag: Int = 0, val children: List<MachTreeNode> = listOf())

@Serializable
data class MachInfo(
    val tree: List<MachTreeNode>,
    val chunkHp: Int = 0,
    val chunkExp: Int = 0,
    /** MachList HP, already doubled like -[GlobalInfo openMachInfo] does. */
    val hp: Int = 0,
    val exp: Int = 0,
    val speed: Float = 0f,
    /** 0 player/bipod, 1 TANK, 2 PLANE, 3 TURRET, 5 BOT. */
    val type: Int = 0,
    /** BOT_A 0, BOT_D 1, BOT_P 2, BOT_R 3, otherwise -1. */
    val refer: Int = -1,
    val radius: Int = 0,
    val coinRate: Int = 0,
    val coin: Int = 0,
    val itemRegen: String? = null,
)

@Serializable
data class WeaponInfo(
    /** Gun 0, Shotgun 1, Laser 2, Railgun 3, EMP 4, Bomb 5, Missile 6, Sniper 7, Nuclear 8, Bullet 9. */
    val wpnType: Int,
    val type: String,
    val dmg: Int,
    val dmgRange: Int,
    val shotRange: Int,
    val shotCnt: Int,
    val shotDly: Float,
    val reloadDly: Float,
    val spd: Float,
    val aimRate: Float,
    val sp1: Float,
    val sp2: Float,
    val uiTile: Int = 0,
    val bulletTile: String? = null,
    /** Trail 5, Smoke 4, Ion 3, Laser 6, Rail 7, Flame 2, Shotgun 8, none 0. */
    val effectType: Int = 0,
    val effectTile: String? = null,
    val shell: Int = 0,
    val explodeTile: String? = null,
    val explodeScale: Float = 1f,
    val fireSound: String? = null,
)

@Serializable
data class MapSpawner(val name: String, val x: Int, val y: Int)

@Serializable
data class StageMap(val spawners: List<MapSpawner> = listOf(), val walls: List<List<List<Float>>> = listOf())

@Serializable
data class OrigData(
    val parts: Map<String, PartsInfo>,
    val machs: Map<String, MachInfo>,
    val weapons: Map<String, WeaponInfo>,
    val items: Map<String, Map<String, String>>,
    val stages: Map<String, StageMap>,
    val machBuildParts: List<Map<String, String>>,
    val machBuildName: List<Map<String, String>>,
    val spawns: Map<String, List<Map<String, String>>> = mapOf(),
    val spAttacks: List<Map<String, String>> = listOf(),
    val baseUpgrades: List<Map<String, String>> = listOf(),
) {
    fun item(code: String): Map<String, String>? = this.items[code]

    /** The rows of ESpawn_NN for stage [stage] (from 1). */
    fun spawnTable(stage: Int): List<Map<String, String>> = this.spawns[stage.toString()] ?: listOf()
}

private val json = Json { ignoreUnknownKeys = true }

/**
 * The original's data as the game itself holds it after loading on the current [ODevice]: orig.json holds the
 * table values as written, and the loaders below apply what -[GlobalInfo openMachInfo], -[GlobalInfo
 * openWeaponInfo] and -[PartsInfo setSocket:X:Y:] do to them.
 */
val origData: OrigData by lazy {
    val raw: OrigData = json.decodeFromString(Gdx.files.internal("data/orig/orig.json").readString("UTF-8"))
    raw.copy(
        parts = raw.parts.mapValues { (_, p) -> loadParts(p) },
        machs = raw.machs.mapValues { (_, m) -> loadMach(m) },
        weapons = raw.weapons.mapValues { (_, w) -> loadWeapon(w) },
    )
}

/**
 * -[PartsInfo setSocket:X:Y:]: socket offsets are cut to whole pixels, then halved on iPhone:
 * iPad `(float)(int)x`, iPhone `(float)(int)x * 0.5`.
 */
private fun loadParts(p: PartsInfo): PartsInfo = p.copy(
    sockets = p.sockets.map { s ->
        s.map { v ->
            val whole = v.toInt().toFloat()
            if (ODevice.isPad) whole else whole * 0.5f
        }
    }
)

/** The end of -[GlobalInfo openMachInfo]: on iPhone, speed * 0.5 and radius (int)((float)radius * 0.5). */
private fun loadMach(m: MachInfo): MachInfo =
    if (ODevice.isPad) m
    else m.copy(speed = m.speed * 0.5f, radius = (m.radius.toFloat() * 0.5f).toInt())

/**
 * -[GlobalInfo openWeaponInfo]: the shot range is ShtRng * 1.5 on every device (orig.json keeps the table's
 * ShtRng in [WeaponInfo.shotRange]); on iPhone the bullet speed, the blast range and the shot range are halved,
 * each cut back to a whole number like the original's int fields.
 */
private fun loadWeapon(w: WeaponInfo): WeaponInfo {
    val shotRange = (w.shotRange.toFloat() * 1.5f).toInt()
    if (ODevice.isPad) return w.copy(shotRange = shotRange)
    return w.copy(
        spd = w.spd * 0.5f,
        // setDmgRange: takes a short (sxth), setShotRange: an int
        dmgRange = (w.dmgRange.toFloat() * 0.5f).toInt().toShort().toInt(),
        shotRange = (shotRange.toFloat() * 0.5f).toInt(),
    )
}
