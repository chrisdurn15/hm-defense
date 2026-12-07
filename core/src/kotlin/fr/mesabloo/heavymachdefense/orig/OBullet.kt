package fr.mesabloo.heavymachdefense.orig

import kotlin.math.min
import kotlin.math.sqrt

/**
 * Port of GobBullet: flies at Speed / 0.0166 pixels a frame (plus or minus 10%) toward a fixed point and
 * explodes there (-[GobBullet setCollide:]). Missiles start at 5% of their speed and gain that much every
 * frame; only the crossfire special's missiles (lockOn) steer toward their point.
 */
class OBullet(val world: OWorld, val info: WeaponInfo) {
    val pos = Vec()
    val dest = Vec()
    val vel = Vec()
    private val spd = Vec()
    val fireVel = Vec()
    var rotate = 0f
    var speed = 0f
    var owner: OMach? = null
    var toPlayer = false
    var lockOn = false
    var drop = false
    var removed = false
    private var shotLen = 0f
    private var prevLen = 0f
    private val velTick = Vec()
    var trail: OTrail? = null
    /** The flame flickers: its effect image is shown every other frame. */
    var effectShown = true
    var bulletScaleX = 1f
    var bulletScaleY = 1f
    val bulletTile: OTile?
    val bulletTileNo: Int
    val effectTile: OTile?

    init {
        // -[GlobalInfo openWeaponInfo]: "Bullet_06" is tile 6 of Blt_Bullet.png
        val parts = this.info.bulletTile?.split("_")
        this.bulletTile = parts?.let { OGfx.tile("Blt_${it[0]}") }
        this.bulletTileNo = parts?.getOrNull(1)?.toIntOrNull() ?: 0
        this.effectTile = this.info.effectTile?.let { OGfx.tile(it, 1, 1) }
    }

    /** -[GobBullet setFire:Angle:X:Y:DestX:DestY:] */
    fun setFire(angle: Float, x: Float, y: Float, destX: Float, destY: Float) {
        this.pos.set(x, y)
        this.dest.set(destX, destY)
        val dx = destX - x
        val dy = destY - y
        this.shotLen = dx * dx + dy * dy
        this.prevLen = this.shotLen * 10f
        this.speed = this.info.spd + ORandom.next01() * this.info.spd * 0.2f - this.info.spd * 0.1f
        this.rotate = angle
        if (this.info.wpnType == 6) {
            this.speed *= 0.05f
            this.spd.set(cosf(angle) * this.speed, sinf(angle) * this.speed)
            if (this.fireVel.x == 0f && this.fireVel.y == 0f) {
                this.vel.set(cosf(angle) * this.speed, sinf(angle) * this.speed)
            }
        } else {
            this.vel.set(cosf(angle) * this.speed, sinf(angle) * this.speed)
        }
        when (this.info.effectType) {
            5, 6, 7 -> {
                val trail = OTrail(this.world, this.effectTile)
                // -[GobBullet setFire:Angle:X:Y:DestX:DestY:]: wind is divided by deviceScale, diffusion and the
                // ribbon's width and block length are multiplied by it
                val ds = this.world.deviceScale
                when (this.info.effectType) {
                    5 -> { trail.windEffect = 20f / ds; trail.diffuseEffect = ds * 0.05f; trail.setTrailWidth(ds * 4f, ds * 16f, 64, 0.2f, 0.5f) }
                    6 -> { trail.windEffect = 0f; trail.diffuseEffect = ds * 0.05f; trail.setTrailWidth(ds * 4f, ds * 16f, 64, 0.3f, 0.3f) }
                    else -> { trail.windEffect = 40f / ds; trail.diffuseEffect = ds * 0.1f; trail.setTrailWidth(ds * 32f, ds * 64f, 64, 0.2f, 0.3f) }
                }
                if (this.fireVel.x == 0f && this.fireVel.y == 0f) trail.addTrailPos(this.pos.x, this.pos.y)
                this.trail = trail
                this.world.trails.add(trail)
            }
        }
        this.info.fireSound?.let { OSound.playFile(it, this.world.soundGain(this.pos)) }
    }

    /** -[GobBullet tick] */
    fun tick() {
        if (this.removed) return
        if (this.fireVel.x != 0f || this.fireVel.y != 0f) {
            // ejected sideways (crossfire missiles), then launched
            this.fireVel.x = easyOut(this.fireVel.x, 0f, 15f, 0.5f)
            this.fireVel.y = easyOut(this.fireVel.y, 0f, 15f, 0.5f)
            this.pos.x += this.fireVel.x
            this.pos.y += this.fireVel.y
            if (this.fireVel.x == 0f && this.fireVel.y == 0f) this.trail?.let { it.addTrailPos(this.pos.x, this.pos.y) }
        } else {
            if (this.info.wpnType == 6) {
                this.vel.x += this.spd.x
                this.vel.y += this.spd.y
                if (this.lockOn) {
                    var toDest = atan2f(this.dest.y - this.pos.y, this.dest.x - this.pos.x)
                    val spdAngle = atan2f(this.spd.y, this.spd.x)
                    if (toDest - spdAngle > PI) toDest -= TWO_PI else if (toDest - spdAngle < -PI) toDest += TWO_PI
                    rotateVec(this.spd, (toDest - spdAngle) / 15f)
                    val angle = atan2f(this.dest.y - this.pos.y, this.dest.x - this.pos.x)
                    this.rotate = wrapToward(this.rotate, angle)
                    rotateVec(this.vel, (angle - this.rotate) / 20f)
                }
                this.rotate = atan2f(this.vel.y, this.vel.x)
            } else if (this.info.wpnType == 3) {
                this.rotate += 0.1f
            } else {
                this.rotate = atan2f(this.vel.y, this.vel.x)
            }
            this.velTick.set(this.vel.x / 0.0166f, this.vel.y / 0.0166f)
            this.pos.x += this.velTick.x
            this.pos.y += this.velTick.y
            this.trail?.addTrailPos(this.pos.x, this.pos.y)
        }

        if (!this.removed && this.fireVel.x == 0f && this.fireVel.y == 0f) {
            val dx = this.dest.x - this.pos.x
            val dy = this.dest.y - this.pos.y
            val lenSq = dx * dx + dy * dy
            if (lenSq < this.shotLen / 3f && (lenSq > this.prevLen || lenSq < this.velTick.lengthSq())) {
                this.setCollide()
            }
            if (this.drop && this.bulletTile != null) {
                this.bulletScaleX = maxOf(0.1f, lenSq / this.shotLen + 0.3f)
                this.bulletScaleY = maxOf(0.1f, lenSq / this.shotLen * 0.7f + 0.6f)
            }
            this.prevLen = lenSq
        }
        if (this.info.effectType == 2) this.effectShown = !this.effectShown
    }

    private fun rotateVec(v: Vec, angle: Float) {
        val c = cosf(angle)
        val s = sinf(angle)
        v.set(v.x * c - v.y * s, v.x * s + v.y * c)
    }

    /** -[GobBullet setCollide:] */
    private fun setCollide() {
        val world = this.world
        if (this.info.effectType == 6 || this.info.effectType == 5) this.trail?.addTrailPos(this.pos.x, this.pos.y)
        if (this.info.dmgRange == 0) {
            // no area: hits the enemies whose radius the bullet ends in (the original only looks at enemies)
            for (enemy in world.enemies.toList()) {
                if (enemy.hp < 1) continue
                val r = (enemy.info?.radius ?: 0).toFloat()
                if (this.pos.dst2(enemy.pos) < r * r) {
                    enemy.onDamage(this.info.dmg, this.owner)
                    this.setSpDamage(enemy)
                    if (this.info.wpnType == 2) this.set2ndDamage(enemy)
                }
            }
        } else {
            when (this.info.wpnType) {
                8 -> world.freeParticle()?.let { p ->
                    p.blendType = OBlend.ADD
                    p.liveTime = 0.25f
                    p.setTile(OGfx.tile("Efx_Nuclear"), 0)
                    p.pos.set(this.pos)
                    p.setScale(0.1f)
                    p.scaleVel = 0.25f
                    p.start()
                }
                4 -> {
                    world.freeParticle()?.let { p ->
                        p.blendType = OBlend.ADD
                        p.liveTime = 0.15f
                        p.setTile(OGfx.tile("Efx_EMP"), 0)
                        p.pos.set(this.pos)
                        p.setScale(0.1f)
                        p.scaleVel = 0.25f
                        p.start()
                    }
                    OGfx.tile("Efx_ExplodeBoss")?.let { tile ->
                        world.freeParticle()?.let { p ->
                            p.blendType = OBlend.ADD
                            p.liveTime = tile.tileCnt * 0.04f
                            p.setTile(tile, 0)
                            p.pos.set(this.pos)
                            p.setTileAni(tile.tileCnt)
                            p.setScale(2f)
                            p.start()
                        }
                    }
                }
            }
            OSound.play(13, world.soundGain(this.pos))
            val victims = if (!this.toPlayer) world.enemies else world.players
            val range = this.info.dmgRange.toFloat()
            for (victim in victims.toList()) {
                if (victim.hp < 1) continue
                val dx = this.pos.x - victim.pos.x
                val dy = this.pos.y - victim.pos.y
                if (absf(dx) >= range || absf(dy) >= range) continue
                val fall = 1f - sqrt(dx * dx + dy * dy) / range
                if (fall <= 0f) continue
                victim.onDamage((this.info.dmg * min(1f, fall + 0.5f)).toInt(), this.owner)
                this.setSpDamage(victim)
            }
        }
        this.info.explodeTile?.let { OGfx.tile("Efx_$it") }?.let { tile ->
            world.freeParticle()?.let { p ->
                p.blendType = OBlend.NORMAL
                p.liveTime = tile.tileCnt * 0.04f
                p.setTile(tile, 0)
                p.pos.set(this.pos)
                p.setTileAni(tile.tileCnt)
                p.setScale(this.info.explodeScale)
                p.start()
            }
        }
        this.removed = true
    }

    /** -[GobBullet setSpDamage:]: railguns set the target burning, EMPs paralyse it (both under the key "EMP"). */
    private fun setSpDamage(victim: OMach) {
        if (this.info.wpnType != 3 && this.info.wpnType != 4) return
        val now = this.world.time
        victim.addSpDamage(SpDamage("EMP", this.info.wpnType, 1f, now + this.info.sp1, this.info.sp2, now))
    }

    /** -[GobBullet set2ndDamage:]: lasers arc to enemies within sp1 of the one hit, for half damage. */
    private fun set2ndDamage(hit: OMach) {
        val world = this.world
        for (enemy in world.enemies.toList()) {
            if (enemy === hit || enemy.hp < 1) continue
            val dx = enemy.pos.x - hit.pos.x
            val dy = enemy.pos.y - hit.pos.y
            val lenSq = dx * dx + dy * dy
            if (lenSq >= this.info.sp1 * this.info.sp1) continue
            enemy.onDamage((this.info.dmg * 0.5f).toInt(), this.owner)
            this.setSpDamage(enemy)
            OGfx.tile("Efx_Lightning")?.let { tile ->
                world.freeParticle()?.let { p ->
                    p.setTile(tile, 0)
                    p.blendType = OBlend.NORMAL
                    p.liveTime = tile.tileCnt * 0.04f
                    p.pos.set(enemy.pos.x - dx * 0.5f, enemy.pos.y - dy * 0.5f)
                    p.setTileAni(tile.tileCnt)
                    p.rotate = atan2f(dy, dx)
                    p.scaleX = sqrt(lenSq) * 0.0078125f
                    // Efx_Lightning is not a retina tile: its thickness is scaled by deviceScale instead
                    p.scaleY = world.deviceScale
                    p.start()
                }
            }
            this.info.explodeTile?.let { OGfx.tile("Efx_$it") }?.let { tile ->
                world.freeParticle()?.let { p ->
                    p.blendType = OBlend.NORMAL
                    p.liveTime = tile.tileCnt * 0.04f
                    p.setTile(tile, 0)
                    p.pos.set(enemy.pos)
                    p.setTileAni(tile.tileCnt)
                    p.setScale(this.info.explodeScale * 0.8f)
                    p.start()
                }
            }
        }
    }
}

private fun Vec.dst2(o: Vec): Float {
    val dx = this.x - o.x
    val dy = this.y - o.y
    return dx * dx + dy * dy
}

/**
 * Port of GobTrailEffect: a ribbon (a triangle strip) of the effect image following a bullet. Points are laid
 * every blockLen along the path (-[GobTrailEffect addTrailPosX:Y:]); the newest, uncommitted point follows the
 * bullet. Each point has a normal of half the ribbon's width, turned at sharp corners
 * (-[GobTrailEffect addValidPosX:Y:IsAdd:]); every frame each point fades after fadeDelay over fadeTime, spreads
 * (diffuseEffect) and drifts (windEffect) along its normal (-[GobTrailEffect tick]).
 */
class OTrail(val world: OWorld, val tile: OTile?) {
    var windEffect = 0f
    var diffuseEffect = 0f
    var blockWidth = 0f
    var blockLen = 0f
    var blockCnt = 0
    var fadeDelay = 0f
    var fadeTime = 0f
    var removed = false

    // posArray (x, y, normal x, normal y, time), vertices (left x, y, right x, y), colours' alpha, coords' v
    var px = FloatArray(0); private set
    var py = FloatArray(0); private set
    private var nx = FloatArray(0)
    private var ny = FloatArray(0)
    private var t = FloatArray(0)
    /** Left and right vertex of each point: x0, y0, x1, y1. */
    var vertices = FloatArray(0); private set
    var alpha = FloatArray(0); private set
    /** The texture's v at each point: the image repeats every two points. */
    var texV = FloatArray(0); private set
    /** The index of the newest (uncommitted) point. */
    var lastPos = 0; private set
    private var oddCoord = false

    /** -[GobTrailEffect setTrailWidth:Len:BlockCnt:FadeDelay:FadeTime:] */
    fun setTrailWidth(width: Float, len: Float, blocks: Int, fadeDelay: Float, fadeTime: Float) {
        this.blockWidth = width
        this.blockLen = len
        this.blockCnt = blocks
        this.fadeDelay = fadeDelay
        this.fadeTime = fadeTime
        val n = blocks + 2
        this.px = FloatArray(n); this.py = FloatArray(n); this.nx = FloatArray(n); this.ny = FloatArray(n)
        this.t = FloatArray(n); this.vertices = FloatArray(n * 4); this.alpha = FloatArray(n); this.texV = FloatArray(n)
        this.lastPos = 0
        this.oddCoord = false
    }

    private fun setVertices(i: Int) {
        this.vertices[i * 4] = this.px[i] + this.nx[i]
        this.vertices[i * 4 + 1] = this.py[i] + this.ny[i]
        this.vertices[i * 4 + 2] = this.px[i] - this.nx[i]
        this.vertices[i * 4 + 3] = this.py[i] - this.ny[i]
    }

    /** -[GobTrailEffect addValidPosX:Y:IsAdd:] */
    private fun addValidPos(x: Float, y: Float, isAdd: Boolean) {
        if (this.px.isEmpty()) return
        if (this.lastPos > this.blockCnt) {
            // the oldest point goes
            for (arr in listOf(this.px, this.py, this.nx, this.ny, this.t, this.alpha, this.texV)) {
                System.arraycopy(arr, 1, arr, 0, arr.size - 1)
            }
            System.arraycopy(this.vertices, 4, this.vertices, 0, this.vertices.size - 4)
            this.lastPos -= 1
        }
        val i = this.lastPos
        this.px[i] = x
        this.py[i] = y
        this.t[i] = this.world.time
        this.texV[i] = if (!this.oddCoord) 1f else 0f
        if (i >= 1) {
            val dx = x - this.px[i - 1]
            val dy = y - this.py[i - 1]
            val len = sqrt(dx * dx + dy * dy)
            this.nx[i] = dy / len * this.blockWidth * 0.5f
            this.ny[i] = -dx / len * this.blockWidth * 0.5f
            if (isAdd && i >= 2) {
                // a sharp enough corner turns the previous point's normal to the corner's bisector
                val w = this.blockWidth
                val l1 = sqrt((x - this.px[i - 1]).let { it * it } + (y - this.py[i - 1]).let { it * it })
                val l2 = sqrt((this.px[i - 2] - this.px[i - 1]).let { it * it } + (this.py[i - 2] - this.py[i - 1]).let { it * it })
                val ax = (x - this.px[i - 1]) / l1 * w
                val ay = (y - this.py[i - 1]) / l1 * w
                val bx = (this.px[i - 2] - this.px[i - 1]) / l2 * w
                val by = (this.py[i - 2] - this.py[i - 1]) / l2 * w
                if (bx * ay - by * ax > 0.1f) {
                    val sx = bx + ax
                    val sy = by + ay
                    val sl = sqrt(sx * sx + sy * sy)
                    val k = w + ORandom.next01() * 6f
                    this.nx[i - 1] = sx / sl * k * 0.5f
                    this.ny[i - 1] = sy / sl * k * 0.5f
                    this.setVertices(i - 1)
                }
            } else {
                this.nx[0] = this.nx[i]
                this.ny[0] = this.ny[i]
                this.setVertices(0)
            }
        } else {
            this.nx[i] = 0f
            this.ny[i] = 0f
        }
        this.setVertices(i)
        this.alpha[i] = 1f
        if (isAdd) {
            this.lastPos += 1
            this.oddCoord = !this.oddCoord
        }
    }

    /** -[GobTrailEffect addTrailPosX:Y:] */
    fun addTrailPos(x: Float, y: Float) {
        if (this.lastPos < 1) {
            this.addValidPos(x, y, true)
        } else {
            var lx = this.px[this.lastPos - 1]
            var ly = this.py[this.lastPos - 1]
            val dx = x - lx
            val dy = y - ly
            val lenSq = dx * dx + dy * dy
            if (lenSq >= this.blockLen * this.blockLen) {
                var count = (kotlin.math.sqrt(lenSq.toDouble()) / this.blockLen.toDouble()).toFloat()
                if (count >= 1f) {
                    val sx = dx / count
                    val sy = dy / count
                    while (true) {
                        lx += sx
                        ly += sy
                        this.addValidPos(lx, ly, true)
                        count += -1f
                        if (count < 1f) break
                    }
                }
            }
        }
        this.addValidPos(x, y, false)
    }

    /** -[GobTrailEffect tick] */
    fun tick() {
        if (this.px.isEmpty()) {
            this.removed = true
            return
        }
        val now = this.world.time
        var alive = false
        for (i in 0..this.lastPos) {
            val age = now - this.t[i]
            if (age > this.fadeDelay) {
                val f = age - this.fadeDelay
                var a = if (f < this.fadeTime) 1f - f / this.fadeTime else 0f
                if (i == 0) a = 0f
                this.alpha[i] = a
                if (a == 0f) continue
            }
            if (this.diffuseEffect != 0f) {
                val d = ORandom.next01() * this.diffuseEffect
                val ex = this.nx[i] * d
                val ey = this.ny[i] * d
                this.vertices[i * 4] += ex
                this.vertices[i * 4 + 1] += ey
                this.vertices[i * 4 + 2] -= ex
                this.vertices[i * 4 + 3] -= ey
            }
            alive = true
            if (this.windEffect != 0f) {
                val wind = this.windEffect
                val s = sinf(this.t[i] * 30f) / (wind + ORandom.next01() * wind * 0.5f)
                val ex = this.nx[i] * s
                val ey = this.ny[i] * s
                this.vertices[i * 4] += ex
                this.vertices[i * 4 + 1] += ey
                this.vertices[i * 4 + 2] += ex
                this.vertices[i * 4 + 3] += ey
            }
        }
        if (this.lastPos < 1 || !alive) this.removed = true
    }
}
