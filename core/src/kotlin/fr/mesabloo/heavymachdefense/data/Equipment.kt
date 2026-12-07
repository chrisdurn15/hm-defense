package fr.mesabloo.heavymachdefense.data

import com.badlogic.gdx.Gdx
import fr.mesabloo.heavymachdefense.orig.ORandom
import fr.mesabloo.heavymachdefense.orig.origData
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

/**
 * The original's equipment rules: which build sets (units and turrets) and special attacks a save owns
 * (GlobalInfo listBuyBuildSet / listBuyAttackSet), which are installed on the battle's slots (MachBuildSet /
 * SpAttackSet onSlot), their levels, and what stage clears give (DlgSummary).
 *
 * A build set is named like its table rows without the level ("MachineGun" for MachineGun_01, _02...); its
 * levels are its rows in MachBuild_Parts / MachBuild_Name, in order.
 */
object Equipment {
    /**
     * -[DlgSummary addNewMach] and addNewItem install a new set only while fewer than 7 buttons are installed
     * (-[DlgBuildMach buildBtnCnt] / -[DlgSpecialAttack buildBtnCnt] < 7). The install buttons follow the same
     * limit.
     */
    const val MAX_INSTALLED = 7

    val MACHINE_SETS = linkedMapOf(
        MachineKind.RIFLE to "MachineGun",
        MachineKind.TANKER to "Tanker",
        MachineKind.MISSILE to "Missile",
        MachineKind.SHOTGUN to "ShotGun",
        MachineKind.HMG to "HMG",
        MachineKind.PLASMA to "PlasmaGun",
        MachineKind.ION to "IonRifle",
        MachineKind.HEAVY_MISSILE to "HeavyMissile",
    )

    val TURRET_SETS = linkedMapOf(
        TurretKind.RIFLE to "RifleTurret",
        TurretKind.MISSILE to "MissileTurret",
        TurretKind.VULCAN to "Vulcan",
        TurretKind.PLASMA to "PlasmaCannon",
        TurretKind.ION to "IonCannon",
        TurretKind.LASER to "LaserTurret",
    )

    /** The special attacks -[DlgSummary addNewItem] chooses from, in the order of its table. */
    val SPECIAL_SETS = linkedMapOf(
        SpecialKind.AIRSTRIKE_BOMB to "AirStrike-Bomb",
        SpecialKind.AIRSTRIKE_MISSILE to "AirStrike-Missile",
        SpecialKind.AIRSTRIKE_NUKE to "AirStrike-Nuclear",
        SpecialKind.AIRSTRIKE_EMP to "AirStrike-EMP",
        SpecialKind.CROSSFIRE_MISSILE to "Crossfire-Missile",
    )

    fun slotOf(name: String): Slot? =
        MACHINE_SETS.entries.firstOrNull { it.value == name }?.let { MachineSlot(it.key) }
            ?: TURRET_SETS.entries.firstOrNull { it.value == name }?.let { TurretSlot(it.key) }

    fun nameOf(slot: Slot): String? = when (slot) {
        is MachineSlot -> MACHINE_SETS[slot.kind]
        is TurretSlot -> TURRET_SETS[slot.kind]
        else -> null
    }

    /** The table rows of a build set, one per level. */
    fun rows(name: String): List<Map<String, String>> =
        (origData.machBuildParts + origData.machBuildName).filter {
            it["MachName"]?.trim()?.substringBeforeLast('_') == name
        }.sortedBy { it["MachName"]?.trim() }

    fun maxLevel(name: String): Int = this.rows(name).size

    /** -[DlgBuildMach upgradeMach:]: the Cr cost of going up from [level] is that level's UpgCost. */
    fun upgradeCost(name: String, level: Int): Long =
        this.rows(name).getOrNull(level - 1)?.get("UpgCost")?.trim()?.toLongOrNull() ?: 0L

    fun level(save: GameSave, slot: Slot): Int = when (slot) {
        is MachineSlot -> save.machineUpgrades[slot.kind] ?: 1
        is TurretSlot -> save.turretUpgrades[slot.kind] ?: 1
        is SpecialSlot -> save.specialUpgrades[slot.kind] ?: 1
        else -> 1
    }

    fun setLevel(save: GameSave, slot: Slot, level: Int) {
        when (slot) {
            is MachineSlot -> save.machineUpgrades[slot.kind] = level
            is TurretSlot -> save.turretUpgrades[slot.kind] = level
            is SpecialSlot -> save.specialUpgrades[slot.kind] = level
        }
    }

    /** The owned build sets, in the order the save got them. */
    fun ownedBuilds(save: GameSave): List<Slot> = save.ownedSets.mapNotNull { this.slotOf(it) }

    fun isInstalled(save: GameSave, slot: Slot): Boolean = when (slot) {
        is SpecialSlot -> save.specialSlots.contains(slot)
        else -> save.buildSlots.contains(slot)
    }

    fun canInstall(save: GameSave, slot: Slot): Boolean =
        !this.isInstalled(save, slot) &&
            (if (slot is SpecialSlot) save.specialSlots.size else save.buildSlots.size) < MAX_INSTALLED

    /**
     * -[DlgBuildMach installMach:] / -[DlgSpecialAttack installAttack:]. The battle lists installed sets in the
     * order they were bought (GlobalInfo listBuyBuildSet), so the slot goes to its place in that order.
     */
    fun install(save: GameSave, slot: Slot) {
        if (!this.canInstall(save, slot)) return
        if (slot is SpecialSlot) {
            save.specialSlots.add(slot)
            val order = save.ownedSpecials
            save.specialSlots.sortBy { s -> order.indexOf((s as SpecialSlot).kind) }
        } else {
            save.buildSlots.add(slot)
            val order = save.ownedSets
            save.buildSlots.sortBy { s -> this.nameOf(s)?.let { order.indexOf(it) } ?: Int.MAX_VALUE }
        }
    }

    /** -[DlgBuildMach uninstallMach:] / -[DlgSpecialAttack uninstallAttack:]. */
    fun uninstall(save: GameSave, slot: Slot) {
        if (slot is SpecialSlot) save.specialSlots.remove(slot) else save.buildSlots.remove(slot)
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** MachRegen: the build sets stage clears can give, with their weights (its commented rows are left out). */
    private val machRegen: List<Map<String, String>> by lazy {
        json.decodeFromString(Gdx.files.internal("data/original/MachRegen.json").readString("UTF-8"))
    }

    /**
     * -[DlgSummary addNewMach]: among the MachRegen sets the save does not own, pick one with
     * random() % (sum of their Rate) against their running sums; buy it, and install it if fewer than 7 are
     * installed. Returns its name, or null when every set is owned.
     */
    fun addNewMach(save: GameSave): String? {
        val names = mutableListOf<String>()
        val sums = mutableListOf<Int>()
        var total = 0
        for (row in this.machRegen) {
            val name = row["MachName"]?.trim() ?: continue
            if (name in save.ownedSets) continue
            total += row["Rate"]?.trim()?.toIntOrNull() ?: 0
            names.add(name)
            sums.add(total)
        }
        if (names.isEmpty() || total <= 0) return null
        val roll = ORandom.next() % total
        val index = sums.indexOfFirst { roll < it }.takeIf { it >= 0 } ?: return null
        val name = names[index]
        save.ownedSets.add(name)
        this.slotOf(name)?.let { slot ->
            if (save.buildSlots.size < MAX_INSTALLED) this.install(save, slot)
        }
        return name
    }

    /**
     * -[DlgSummary addNewItem]: one of the five special attacks (random() % 5), random() % 4 + 1 uses of it;
     * bought (owned from now on), and installed if fewer than 7 are installed.
     */
    fun addNewItem(save: GameSave): Pair<SpecialKind, Int> {
        val kind = SPECIAL_SETS.keys.toList()[ORandom.next() % 5]
        val count = ORandom.next() % 4 + 1
        if (kind !in save.ownedSpecials) save.ownedSpecials.add(kind)
        save.specialCount[kind] = (save.specialCount[kind] ?: 0) + count
        val slot = SpecialSlot(kind)
        if (save.specialSlots.size < MAX_INSTALLED) this.install(save, slot)
        return kind to count
    }

    /**
     * Saves made before owned sets were recorded: everything on a slot is owned. (A new save starts like
     * -[GlobalInfo selectSlot:] makes one, see [GameSave].)
     */
    fun normalize(save: GameSave) {
        for (slot in save.buildSlots) this.nameOf(slot)?.let { if (it !in save.ownedSets) save.ownedSets.add(it) }
        for (slot in save.specialSlots) (slot as? SpecialSlot)?.kind?.let {
            if (it !in save.ownedSpecials) save.ownedSpecials.add(it)
        }
    }
}
