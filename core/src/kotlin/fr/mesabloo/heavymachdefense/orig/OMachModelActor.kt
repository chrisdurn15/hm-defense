package fr.mesabloo.heavymachdefense.orig

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable

/**
 * A picture of a machine built from the original's parts, facing up, like the original's UI models
 * (machines made with uiModel set: no weapons firing, no AI).
 */
class OMachModelActor private constructor(private val mach: OPlayerMach, maxSize: Float) : Actor() {
    companion object {
        /** A world that only holds UI models. */
        private val uiWorld by lazy { OWorld(999, 0, 1, 1, 1) }

        /** A machine from its MachInfo name (turrets, tankers, bots). */
        fun fromName(name: String, maxSize: Float): OMachModelActor {
            val mach = OPlayerMach(uiWorld)
            mach.uiModel = true
            mach.makeMachFromName(name)
            mach.setDir(PI / 2f)
            return OMachModelActor(mach, maxSize)
        }

        /** A walking unit from its build row (MachBuild_Parts name, for example "MachineGun_03"). */
        fun fromBuild(buildName: String, maxSize: Float): OMachModelActor? {
            val row = origData.machBuildParts.firstOrNull { it["MachName"]?.trim() == buildName } ?: return null
            val mach = OPlayerMach(uiWorld)
            mach.uiModel = true
            mach.setParts("DummyParts", 0)
            origData.item(row["Foot"]!!.trim())?.get("strParam")?.trim()?.let { mach.setParts(it, 2) }
            origData.item(row["Armor"]!!.trim())?.get("strParam")?.trim()?.let { mach.setParts(it, 3) }
            origData.item(row["Weapon"]!!.trim())?.get("strParam")?.trim()?.let { mach.setParts(it, 4) }
            mach.setDir(PI / 2f)
            return OMachModelActor(mach, maxSize)
        }
    }

    private var drawScale = 1f
    private var centerX = 0f
    private var centerY = 0f

    init {
        this.touchable = Touchable.disabled
        this.mach.parts.forEach { if (it.info.type != 7) it.rotate = this.mach.rotate }
        this.mach.parts.forEach { it.refreshRotationPos() }
        // bounds of the parts in screen units (each image's half size around its centre; part positions are in
        // points)
        val u = OGfx.unitsPerPoint
        var minX = 0f
        var minY = 0f
        var maxX = 0f
        var maxY = 0f
        for (part in this.mach.parts) {
            val tile = part.tile ?: continue
            val half = kotlin.math.max(tile.tileWidth, tile.tileHeight) * OGfx.unitsPerTexel(tile) / 2f
            minX = kotlin.math.min(minX, part.rotPos.x * u - half)
            maxX = kotlin.math.max(maxX, part.rotPos.x * u + half)
            minY = kotlin.math.min(minY, part.rotPos.y * u - half)
            maxY = kotlin.math.max(maxY, part.rotPos.y * u + half)
        }
        val size = kotlin.math.max(maxX - minX, maxY - minY).coerceAtLeast(1f)
        this.drawScale = kotlin.math.min(1f, maxSize / size)
        this.centerX = (minX + maxX) / 2f
        this.centerY = (minY + maxY) / 2f
        this.setSize(maxSize, maxSize)
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        val cx = this.x + this.width / 2f
        val cy = this.y + this.height / 2f
        OGfx.resetBlend(batch)
        val u = OGfx.unitsPerPoint
        for (part in this.mach.parts) {
            val tile = part.tile ?: continue
            OGfx.draw(
                batch, tile, part.tileNo,
                cx + (part.rotPos.x * u - this.centerX) * this.drawScale,
                cy + (part.rotPos.y * u - this.centerY) * this.drawScale,
                part.rotate, this.drawScale, this.drawScale, parentAlpha * this.color.a, OBlend.NORMAL, part.reverse
            )
        }
        batch.setColor(1f, 1f, 1f, 1f)
    }
}

/** Names of the build rows (MachBuild_Parts) of each kind of walking unit. */
val MACHINE_BUILD_NAMES = mapOf(
    fr.mesabloo.heavymachdefense.data.MachineKind.RIFLE to "MachineGun",
    fr.mesabloo.heavymachdefense.data.MachineKind.HMG to "HMG",
    fr.mesabloo.heavymachdefense.data.MachineKind.MISSILE to "Missile",
    fr.mesabloo.heavymachdefense.data.MachineKind.HEAVY_MISSILE to "HeavyMissile",
    fr.mesabloo.heavymachdefense.data.MachineKind.SHOTGUN to "ShotGun",
    fr.mesabloo.heavymachdefense.data.MachineKind.PLASMA to "PlasmaGun",
    fr.mesabloo.heavymachdefense.data.MachineKind.ION to "IonRifle",
)

/** The original's picture of a unit kind at a level (tankers are MachInfo machines, the others are built from parts). */
fun machinePicture(kind: fr.mesabloo.heavymachdefense.data.MachineKind, level: Int, maxSize: Float): Actor? =
    if (kind == fr.mesabloo.heavymachdefense.data.MachineKind.TANKER) OMachModelActor.fromName("Tanker_%02d".format(level), maxSize)
    else OMachModelActor.fromBuild("%s_%02d".format(MACHINE_BUILD_NAMES[kind], level), maxSize)
