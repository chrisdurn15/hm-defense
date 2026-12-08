package fr.mesabloo.heavymachdefense.data

import fr.mesabloo.heavymachdefense.data.SpecialKind
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.util.*

@Serializable
data class GameSave(
    @Serializable(with = DateTimestampSerializer::class)
    var creationDate: Date,
    @Serializable(with = DateTimestampSerializer::class)
    var lastAccessedDate: Date,
    var lastStageCompleted: Int = 0,
    /** How many times each stage has been cleared (stage number -> clears). */
    var stageClears: HashMap<Int, Int> = hashMapOf(),
    var credits: Long = 0L,
    var name: String = "<<placeholder>>",
    var machineUpgrades: HashMap<MachineKind, Int> = hashMapOf(
        MachineKind.RIFLE to 1,
        MachineKind.MISSILE to 1,
        MachineKind.HMG to 1,
        MachineKind.SHOTGUN to 1,
        MachineKind.PLASMA to 1,
        MachineKind.ION to 1,
        MachineKind.HEAVY_MISSILE to 1,
        MachineKind.TANKER to 1
    ),
    var turretUpgrades: HashMap<TurretKind, Int> = hashMapOf(
        TurretKind.RIFLE to 1,
        TurretKind.MISSILE to 1,
        TurretKind.VULCAN to 1,
        TurretKind.PLASMA to 1,
        TurretKind.ION to 1,
        TurretKind.LASER to 1
    ),
    var mainUpgrades: HashMap<UpgradeKind, Int> = hashMapOf(
        UpgradeKind.BASE_CANNON to 1,
        UpgradeKind.BASE_DEFENSE to 1,
        UpgradeKind.BUILD_TIME to 1,
        UpgradeKind.CR_RESEARCH to 1,
        UpgradeKind.CELL_RESEARCH to 1,
        UpgradeKind.CELL_STORAGE to 1
    ),
    var specialUpgrades: HashMap<SpecialKind, Int> = hashMapOf(
        SpecialKind.AIRSTRIKE_BOMB to 1,
        SpecialKind.AIRSTRIKE_MISSILE to 1,
        SpecialKind.AIRSTRIKE_NUKE to 1,
        SpecialKind.AIRSTRIKE_EMP to 1,
        SpecialKind.CROSSFIRE_MISSILE to 1
    ),
    /**
     * The installed build sets, in the battle's order. -[GlobalInfo selectSlot:] starts a new save with
     * MachineGun, Tanker, Missile and RifleTurret, all installed.
     */
    var buildSlots: MutableList<Slot> = mutableListOf(
        MachineSlot(MachineKind.RIFLE),
        MachineSlot(MachineKind.TANKER),
        MachineSlot(MachineKind.MISSILE),
        TurretSlot(TurretKind.RIFLE),
    ),
    /** The installed special attacks: a new save has AirStrike-Bomb, -Missile and -Nuclear installed. */
    var specialSlots: MutableList<Slot> = mutableListOf(
        SpecialSlot(SpecialKind.AIRSTRIKE_BOMB),
        SpecialSlot(SpecialKind.AIRSTRIKE_MISSILE),
        SpecialSlot(SpecialKind.AIRSTRIKE_NUKE),
    ),
    /** Uses of each special attack: a new save has 2 bombs, 2 missiles and 1 nuclear strike. */
    var specialCount: HashMap<SpecialKind, Int> = hashMapOf(
        SpecialKind.AIRSTRIKE_BOMB to 2,
        SpecialKind.AIRSTRIKE_MISSILE to 2,
        SpecialKind.AIRSTRIKE_NUKE to 1,
        SpecialKind.AIRSTRIKE_EMP to 0,
        SpecialKind.CROSSFIRE_MISSILE to 0
    ),
    /** The build sets owned (GlobalInfo listBuyBuildSet), by original name, in the order they were bought. */
    var ownedSets: MutableList<String> = mutableListOf("MachineGun", "Tanker", "Missile", "RifleTurret"),
    /** The special attacks owned (GlobalInfo listBuyAttackSet), in the order they were bought. */
    var ownedSpecials: MutableList<SpecialKind> = mutableListOf(
        SpecialKind.AIRSTRIKE_BOMB,
        SpecialKind.AIRSTRIKE_MISSILE,
        SpecialKind.AIRSTRIKE_NUKE,
    ),
    /** The score (the original's slot data 0x2054): a first clear of stage n (from 0) adds n * 1000 + 1000. */
    var score: Long = 0L,
    /**
     * The help counter (slot data 0xc): -[GobWorld setStage:] opens the help while it is at most 4, then adds 5,
     * so the help opens on a save's first battle.
     */
    var helpCount: Int = 0
) {
    companion object {
        /**
         * The preferences file holding the saves. On iPhone libGDX writes Library/<name>.plist and does not create
         * folders, so "hm-defense/saves" was never written (the write fails silently) and saves vanished once
         * the game read them back. iPhone uses a name without a folder; the desktop keeps its old place.
         */
        val PREFERENCES_PATH: String
            get() = if (com.badlogic.gdx.Gdx.app.type == com.badlogic.gdx.Application.ApplicationType.iOS) "hm-defense-saves"
            else "hm-defense/saves"
    }
}

object DateTimestampSerializer : KSerializer<Date> {
    override val descriptor: SerialDescriptor
        get() = PrimitiveSerialDescriptor("Date", PrimitiveKind.LONG)

    override fun deserialize(decoder: Decoder): Date = Date(decoder.decodeLong())

    override fun serialize(encoder: Encoder, value: Date) = encoder.encodeLong(value.time)
}