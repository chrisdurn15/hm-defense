package fr.mesabloo.heavymachdefense.orig

/**
 * Port of GobAirStrike: a plane comes in from 1200 pixels away (heading up the map, up to 0.2 off straight),
 * at 4 pixels a frame gaining 1% a frame. Param2 seconds after the order it drops its ShtCnt bombs or
 * missiles within 0.3 seconds, each at a random spot around the target (up to AimRt x 120 pixels away).
 */
class OAirStrike(val world: OWorld, item: Map<String, String>) {
    val weapon: WeaponInfo?
    private var attackCount: Int
    private var delay: Float
    val pos = Vec()
    private val vec = Vec()
    private val attackPos = Vec()
    var rotate = 0f
    val scale = 1.3f
    private var startTime = 0f
    private var fireDelay = 0f
    private var fireTime = 0f
    var done = false
    val tile: OTile? = OGfx.tile("Airplane")

    init {
        val name = "%s_%02d".format(item["strParam"]!!.trim(), item["Param1"]!!.trim().toFloat().toInt())
        this.weapon = origData.weapons[name]
        this.attackCount = this.weapon?.shotCnt ?: 0
        this.delay = item["Param2"]?.trim()?.toFloatOrNull() ?: 0f
    }

    /** -[GobAirStrike setAttackPosX:Y:] */
    fun setAttackPos(x: Float, y: Float) {
        this.attackPos.set(x, y)
        val vx = ORandom.next01() * 0.4f - 0.2f
        val len = kotlin.math.sqrt(vx * vx + 1f)
        this.vec.set(vx / len, 1f / len)
        // the heading is scaled by deviceScale: the plane starts 1200 * deviceScale away and flies at
        // 4 * deviceScale a frame
        this.vec.set(this.vec.x * this.world.deviceScale, this.vec.y * this.world.deviceScale)
        this.pos.set(x - this.vec.x * 1200f, y - this.vec.y * 1200f)
        this.rotate = atan2f(this.vec.y, this.vec.x)
        targetMarker(this.world, x, y, 3f)
        this.vec.set(this.vec.x * 4f, this.vec.y * 4f)
        OSound.play(5)
        this.startTime = this.world.time + this.delay
        this.fireDelay = 0.3f / this.attackCount.coerceAtLeast(1)
        this.fireTime = 0f
    }

    /** -[GobAirStrike tick] */
    fun tick() {
        this.pos.x += this.vec.x
        this.pos.y += this.vec.y
        this.vec.x += this.vec.x * 0.01f
        this.vec.y += this.vec.y * 0.01f
        val now = this.world.time
        val weapon = this.weapon
        if (now > this.startTime && this.attackCount >= 1 && weapon != null) {
            if (now > this.fireTime) {
                val angle = ORandom.next01() * PI * 2f
                val c = cosf(angle)
                val s = sinf(angle)
                // computed term by term like the original, then scaled by deviceScale
                val r1 = ORandom.next01() * weapon.aimRate
                val r2 = ORandom.next01() * weapon.aimRate
                val distance = (r1 * 120f + r2 * 120f - weapon.aimRate * 120f) * this.world.deviceScale
                val bullet = OBullet(this.world, weapon)
                bullet.toPlayer = false
                bullet.drop = true
                bullet.setFire(
                    this.rotate,
                    this.pos.x + c * distance * 0.3f, this.pos.y + s * distance * 0.3f,
                    this.attackPos.x + c * distance, this.attackPos.y + s * distance
                )
                this.world.addBullet(bullet)
                this.attackCount -= 1
                this.fireTime = now + this.fireDelay
            }
        } else if (now > this.startTime + 4f) {
            this.done = true
        }
    }
}

/** The spinning target sign the original shows where an attack or a turret goes (Target.png). */
fun targetMarker(world: OWorld, x: Float, y: Float, liveTime: Float) {
    val p = world.freeParticle() ?: return
    p.setTile(OGfx.tile("Target"), 0)
    p.blendType = OBlend.ADD
    p.liveTime = liveTime
    p.pos.set(x, y)
    p.setScale(15f)
    p.easyOutScale = 1.5f
    p.easyOutValue = 6f
    p.rotVel = 0.1f
    p.start()
}

/**
 * -[GobWorld setAirstrike:To:] and -[GobWorld setCrossfire:To:]: calls in a special attack bought as the
 * item [itemCode] (for example "02013": air-strike missile, level 3). Returns whether it went off: a crossfire
 * with no unit able to fire fails, and -[DlgSpecialAttack setAttack] then keeps the use.
 */
fun OWorld.launchSpecial(itemCode: String, x: Float, y: Float): Boolean {
    val item = origData.item(itemCode) ?: return false
    val kind = item["strParam"]?.trim() ?: return false
    if (kind.startsWith("AS_")) {
        val strike = OAirStrike(this, item)
        strike.setAttackPos(x, y)
        this.strikes.add(strike)
        return true
    }
    // crossfire: every walking unit below the point, more than 100 and at most its range away, fires
    val weapon = origData.weapons["%s_%02d".format(kind, item["Param1"]!!.trim().toFloat().toInt())] ?: return false
    var fired = false
    for (mach in this.players.toList()) {
        if (mach !is OPlayerMach || mach.hp < 1 || mach.machType != 0) continue
        if (mach.pos.y >= y) continue
        val dx = x - mach.pos.x
        val dy = y - mach.pos.y
        val distSq = dx * dx + dy * dy
        if (distSq <= 10000f || distSq > (weapon.shotRange * weapon.shotRange).toFloat()) continue
        mach.setSpAttack(weapon, x, y)
        fired = true
    }
    targetMarker(this, x, y, if (fired) 3f else 0.5f)
    OSound.play(if (fired) 5 else 4)
    return fired
}

/**
 * -[GobHvM_Player setSpAttack:To:]: the unit fires ShtCnt homing missiles, alternately to its left and right
 * (1.5 to 3 radians off its aim), each toward a point up to 15 pixels from the target.
 */
fun OPlayerMach.setSpAttack(weapon: WeaponInfo, x: Float, y: Float) {
    val aim = this.partsBody?.rotate ?: this.rotate
    for (i in 0 until weapon.shotCnt) {
        val off = ORandom.next01() * 1.5f
        val side = if (i and 1 != 0) -1.5f - off else off + 1.5f
        val bullet = OBullet(this.world, weapon)
        bullet.owner = this
        bullet.toPlayer = false
        bullet.lockOn = true
        bullet.setFire(
            aim + side, this.pos.x, this.pos.y,
            x + (ORandom.next01() * 30f - 15f), y + (ORandom.next01() * 30f - 15f)
        )
        this.world.addBullet(bullet)
    }
}
