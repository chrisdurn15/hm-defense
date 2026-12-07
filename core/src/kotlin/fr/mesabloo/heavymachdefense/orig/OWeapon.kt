package fr.mesabloo.heavymachdefense.orig

import kotlin.math.sqrt

/**
 * Port of PartsController_Weapon: fires the weapon of one part in bursts (ShtCnt shots ShtDly apart, then
 * RldDly to reload) at the machine's target, once the machine says it is aimed (weaponReady).
 * Gun and Sniper hit at once (a tracer, a hit animation, a spent shell); other weapons fire bullets.
 */
open class OWeaponController(val mach: OMach, val part: OParts, val info: WeaponInfo) {
    var fireLeft = 0
    var fireTime = 0f
    /** Fire without a target, straight ahead (-[PartsController_Weapon setFire:]). */
    var isFire = false
    var isUiWpnL = false
    var isUiWpnR = false
    private var fireBound = 0f

    /** -[PartsController_Weapon setReload] */
    fun setReload() {
        this.fireLeft = 0
        this.fireTime = this.mach.world.time
    }

    open fun tick() {
        this.fire()
        // recoil: the weapon kicks back 5 pixels and eases forward
        if (this.fireBound != 0f) {
            this.fireBound = if (absf(this.fireBound) > 0.01f) this.fireBound + (0f - this.fireBound) / 10f else 0f
            this.part.setAddPosX(this.fireBound)
        }
    }

    private fun fire() {
        val world = this.mach.world
        val target = this.mach.target
        if ((target == null || target.hp <= 0) && !this.isFire) return
        if (this.mach.spStatusFlag and 2 != 0) return
        val now = world.time
        if (this.fireLeft <= 0 && now - this.fireTime >= this.info.reloadDly) this.fireLeft = this.info.shotCnt
        if (this.fireLeft < 1) return
        if (now - this.fireTime < this.info.shotDly) return
        if (!this.mach.weaponReady) return

        val muzzle: Vec
        val dest: Vec
        if (target != null) {
            val dx = target.pos.x - this.mach.pos.x
            val dy = target.pos.y - this.mach.pos.y
            if (dx * dx + dy * dy >= (this.info.shotRange * this.info.shotRange).toFloat()) return
            muzzle = this.part.muzzlePos().also { it.x += this.mach.pos.x; it.y += this.mach.pos.y }
            this.part.nextMuzzle()
            // n is the weapon's side; the shot lands short of the side offset and spreads with distance
            val nx = sinf(this.part.rotate)
            val ny = -cosf(this.part.rotate)
            val tx = target.pos.x - muzzle.x
            val ty = target.pos.y - muzzle.y
            val spread = cross(nx, ny, tx, ty) * 0.1f * this.info.aimRate
            val side = dot(nx, ny, tx, ty) * 0.5f * this.info.aimRate
            dest = Vec(
                target.pos.x - nx * side + (ORandom.next01() * (spread + spread) - spread),
                target.pos.y - ny * side + (ORandom.next01() * (spread + spread) - spread)
            )
        } else {
            muzzle = this.part.muzzlePos().also { it.x += this.mach.pos.x; it.y += this.mach.pos.y }
            this.part.nextMuzzle()
            val angle = this.part.rotate + (ORandom.next01() * 0.1f - 0.05f)
            val distance = this.info.shotRange * 0.8f + ORandom.next01() * this.info.shotRange * 0.2f
            dest = Vec(muzzle.x + cosf(angle) * distance, muzzle.y + sinf(angle) * distance)
        }

        var fired = false
        while (this.fireLeft >= 1 && world.time >= this.fireTime + this.info.shotDly) {
            fired = true
            this.fireLeft -= 1
            this.fireTime = world.time
            this.muzzleFlash(muzzle)
            when (this.info.wpnType) {
                0 -> this.instantHit(muzzle, dest, 0.03f, 0.6f)
                7 -> this.instantHit(muzzle, dest, 0.05f, 0.7f)
                else -> {
                    val bullet = OBullet(world, this.info)
                    bullet.owner = this.mach
                    bullet.toPlayer = this.mach.enemy
                    bullet.setFire(atan2f(dest.y - muzzle.y, dest.x - muzzle.x), muzzle.x, muzzle.y, dest.x, dest.y)
                    world.addBullet(bullet)
                }
            }
        }
        if (fired) {
            this.fireBound = this.mach.world.deviceScale * -5f
            this.info.fireSound?.let { OSound.playFile(it, world.soundGain(this.mach.pos)) }
        }
    }

    private fun muzzleFlash(at: Vec) {
        val p = this.mach.world.freeParticle() ?: return
        p.liveTime = 0.1f
        p.setTile(OGfx.tile("Efx_Fire"), ORandom.next() % 12)
        p.pos.set(at)
        p.rotate = ORandom.next01() * PI * 2f
        p.start()
    }

    /** Gun (frame 0.03 s, shell scale 0.6) and Sniper (0.05 s, 0.7): the shot hits the target at once. */
    private fun instantHit(muzzle: Vec, dest: Vec, frameTime: Float, shellScale: Float) {
        val world = this.mach.world
        val dx = dest.x - muzzle.x
        val dy = dest.y - muzzle.y
        val angle = atan2f(dy, dx)
        this.info.explodeTile?.let { OGfx.tile("Efx_$it") }?.let { tile ->
            world.freeParticle()?.let { p ->
                p.blendType = OBlend.NORMAL
                p.liveTime = tile.tileCnt * frameTime
                p.setTile(tile, 0)
                p.pos.set(dest)
                if (this.info.wpnType == 0) {
                    p.rotate = angle
                    p.setScale(this.info.explodeScale)
                }
                p.setTileAni(tile.tileCnt)
                p.start()
            }
        }
        world.freeParticle()?.let { p ->
            p.setTile(OGfx.tile("Efx_BulletTrail"), 0)
            p.blendType = OBlend.ADD
            p.liveTime = 0.1f
            p.pos.set(muzzle.x + dx * 0.5f, muzzle.y + dy * 0.5f)
            p.rotate = angle
            p.scaleX = sqrt(dx * dx + dy * dy) * 0.015625f
            // Efx_BulletTrail is not a retina tile: its thickness is scaled by deviceScale instead
            p.scaleY = world.deviceScale
            p.start()
        }
        world.freeParticle()?.let { p ->
            val side = if (this.isUiWpnL) PI / 2f else -PI / 2f
            val shellAngle = this.part.rotate + side + (ORandom.next01() * 2f - 1f)
            val speed = ORandom.next01() * 2f + 1.5f
            p.setTile(OGfx.tile("BulletShell"), 0)
            p.liveTime = ORandom.next01() * 0.3f + 0.3f
            p.pos.set(this.mach.pos.x + this.part.rotPos.x, this.mach.pos.y + this.part.rotPos.y)
            p.setScale(shellScale)
            p.scaleVel = -0.004f
            p.rotVel = 0.4f
            p.vel.set(cosf(shellAngle) * speed, sinf(shellAngle) * speed)
            p.velAdd = -0.05f
            p.blendType = OBlend.NORMAL
            p.start()
        }
        val target = this.mach.target ?: return
        target.onDamage(this.info.dmg, this.mach)
    }
}

/**
 * Port of PartsController_WeaponAI: turns its part toward the target a tenth of the way each frame (and
 * sweeps gently when there is none), then fires like [OWeaponController]. Machines that are not bipods
 * are aimed when the part is within 0.1 radian.
 */
class OWeaponAI(mach: OMach, part: OParts, info: WeaponInfo) : OWeaponController(mach, part, info) {
    private val startTime = mach.world.time

    override fun tick() {
        if (!this.mach.uiModel && this.mach.hp >= 1) {
            val target = this.mach.target
            if (target != null && target.hp >= 1) {
                val angle = atan2f(target.pos.y - this.mach.pos.y, target.pos.x - this.mach.pos.x)
                this.part.rotate = wrapToward(this.part.rotate, angle)
                this.part.rotate += (angle - this.part.rotate) / 10f
                if (this.mach.machType != 0) this.mach.weaponReady = absf(this.part.rotate - angle) < 0.1f
            } else {
                this.part.rotate = wrapToward(this.part.rotate, this.mach.rotate)
                val sweep = this.mach.rotate + cosf((this.mach.world.time - this.startTime) * 0.5f) * 0.5f
                this.part.rotate += (sweep - this.part.rotate) * 0.125f
            }
        }
        super.tick()
    }
}
