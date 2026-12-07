package fr.mesabloo.heavymachdefense.orig

/**
 * Port of GobHvM_Player: the player's units, turrets, builder bots and base.
 */
class OPlayerMach(world: OWorld) : OMach(world) {
    var isOrder = false
    private var stopDelay = 0f
    private var nextAttackCheck = 0f
    /** A builder bot turns into this machine when it reaches its destination (-[GobHvM_Player aiBot]). */
    var postBuild: String? = null
    var isTransform = false
    /** When the last item was picked up (shows the item above the unit for 0.6 s). */
    var pickupTime = 0f
    var pickupText: String? = null

    init {
        this.info = origData.machs["Player"]
        this.machType = 0
    }

    /** -[GobHvM_Player tick] */
    override fun tick() {
        if (!this.uiModel) {
            if (this.hp >= 1) {
                when (this.machType) {
                    5 -> this.aiBot()
                    3 -> this.aiAttack()
                    0, 1 -> {
                        this.aiAttack()
                        this.aiMove()
                    }
                }
            } else if (this.isTransform) {
                this.removed = true
                return
            }
        }
        if (this.pickupTime != 0f && this.world.time - this.pickupTime > 0.6f + 1f) {
            this.pickupTime = 0f
            this.pickupText = null
        }
        super.tick()
    }

    /**
     * -[GobHvM_Player aiMove]: every 1 to 3 seconds, a unit with nothing to chase steps up to 160 pixels
     * forward (16 pixels of side jitter, staying within 110 of the middle), never past 0.8 of its range below
     * the attack line, and around allies in the way (checkMoveAhead:).
     */
    private fun aiMove() {
        val now = this.world.time
        if (now > this.stopDelay && !this.isOrder && !(this.target != null && this.moveToTarget)) {
            val line = this.world.attackLineY
            if (this.pos.y < line + this.targetRange * -0.8f) {
                // the jitter, the side limits and the step are all scaled by deviceScale here
                val ds = this.world.deviceScale
                val jitter = ds * 16f
                var x = this.pos.x + (ORandom.next01() * (jitter + jitter) - jitter)
                if (x < ds * -110f) x = ds * -110f
                else if (x > ds * 110f) x = ds * 110f
                var y = this.pos.y + ds * 160f
                val limit = line + this.targetRange * -0.8f
                if (y > limit) y = limit
                this.stopDelay = now + ORandom.next01() * 2f + 1f
                this.checkMoveAhead(x, y)
            }
        }
        if (this.isOrder && absf(this.pos.x - this.dest.x) <= 4f && absf(this.pos.y - this.dest.y) <= 4f) {
            this.isOrder = false
            this.stopDelay = now + ORandom.next01() + 1f
        }
        if (this.pos.y > this.world.topPlayerPos) this.world.topPlayerPos = this.pos.y
    }

    /**
     * -[GobHvM_Player checkMoveAhead:]: when allies stand within 160 pixels ahead, try headings 0.2 radian
     * apart, alternately left and right, up to 60 degrees, and walk the first clear one.
     */
    private fun checkMoveAhead(destX: Float, destY: Float) {
        var dx = destX - this.pos.x
        var dy = destY - this.pos.y
        val len = kotlin.math.sqrt(dx * dx + dy * dy)
        if (len > 0f) { dx /= len; dy /= len }
        val look = this.world.deviceScale * 160f
        val ahead = this.world.players.filter {
            it !== this && it.hp >= 1 &&
                it.pos.y > this.pos.y + this.radius && it.pos.y < this.pos.y + look &&
                absf(it.pos.x - this.pos.x) < look
        }
        if (ahead.isEmpty()) {
            this.setDestPos(destX, destY)
            return
        }
        var finalX = destX
        var finalY = destY
        var angle = 0f
        var side = 0
        var tryX = dx
        var tryY = dy
        var searching = true
        while (searching) {
            var blocked = false
            for (other in ahead) {
                val ox = other.pos.x - this.pos.x
                val oy = other.pos.y - this.pos.y
                val along = dot(tryX, tryY, ox, oy)
                if (along > this.radius && along < look && absf(cross(tryX, tryY, ox, oy)) < other.radius) {
                    blocked = true
                    break
                }
            }
            if (!blocked) {
                finalX = this.pos.x + tryX * look
                finalY = this.pos.y + tryY * look
                break
            }
            if (side == 0) {
                angle += 0.2f
                tryX = dx * cosf(angle) - dy * sinf(angle)
                tryY = dx * sinf(angle) + dy * cosf(angle)
                side = 1
            } else {
                tryX = dx * cosf(-angle) - dy * sinf(-angle)
                tryY = dx * sinf(-angle) + dy * cosf(-angle)
                side = 0
            }
            if (angle > 1.0472f) searching = false
        }
        this.setDestPos(finalX, finalY)
    }

    /**
     * -[GobHvM_Player aiAttack]: once a second, a unit without a target takes the closest living enemy in
     * range; railgun units prefer enemies that are not burning yet. It chases it (moveToTarget) only while
     * the enemy is below the attack line.
     */
    private fun aiAttack() {
        val now = this.world.time
        if (now <= this.nextAttackCheck) return
        if (this.target != null && this.spAttackFlag == 0) return
        var best = this.targetRange * this.targetRange
        var found = false
        for (enemy in this.world.enemies.toList()) {
            if (enemy.hp < 1) continue
            val d = this.distSq(enemy)
            if (d >= best) continue
            if (this.spAttackFlag != 0) {
                if (enemy.spStatusFlag and this.spAttackFlag == 0) {
                    this.setTarget(enemy)
                    this.moveToTarget = false
                    found = true
                    best = d
                } else if (!found) {
                    this.setTarget(enemy)
                    this.moveToTarget = enemy.pos.y < this.world.attackLineY + this.targetRange * 0.8f
                    this.isOrder = false
                }
            } else {
                this.setTarget(enemy)
                this.moveToTarget = enemy.pos.y < this.world.attackLineY + this.targetRange * 0.8f
                this.isOrder = false
                best = d
            }
        }
        this.nextAttackCheck = now + 1f
    }

    /** -[GobHvM_Player aiBot]: a builder that has arrived becomes its turret. */
    private fun aiBot() {
        val name = this.postBuild ?: return
        if (absf(this.pos.x - this.dest.x) > 4f || absf(this.pos.y - this.dest.y) > 4f) return
        if (this.machState != 0) return
        this.hp = 0
        this.isTransform = true
        this.world.killPlayer(this)
        this.world.addPlayerMachWithName(name, this.dest.x, this.dest.y)
    }

    /** -[GobHvM_Player checkObjectCollide]: walls, then other ground units (not bases, planes or bots). */
    override fun checkObjectCollide() {
        super.checkObjectCollide()
        if (this.machType == 2 || this.isBase) return
        for (other in this.world.players.toList()) {
            if (other === this || other.hp < 1 || other.isBase) continue
            if (other.machType == 2 || other.machType == 5) continue
            this.onCollideObject(other)
        }
    }

    /** -[GobHvM_Player pickupItem:Count:] */
    fun pickupItem(item: Map<String, String>, count: Int) {
        when (item["Type"]) {
            "Coin" -> this.world.onCredits(count)
            "Mineral" -> {
                // cells: added, then cut back to the cap
                this.world.mineral += count.toFloat()
                if (this.world.mineral > this.world.maxMineral) this.world.mineral = this.world.maxMineral
            }
        }
        this.pickupTime = this.world.time
        this.pickupText = item["Name"]
        OSound.play(3)
    }

    /** -[GobHvM_Player onCrash]: bipod wrecks keep their body and feet; the world counts the loss. */
    override fun onCrash() {
        super.onCrash()
        this.parts.forEach { it.layer = 1 }
        if (this.machType == 0) {
            this.partsWpnL?.let { this.parts.remove(it) }
            this.partsWpnR?.let { this.parts.remove(it) }
        } else {
            val keep = this.parts.firstOrNull()
            this.parts.retainAll { it === keep }
        }
        this.world.killPlayer(this)
        this.crashTime = this.world.time + 3f + ORandom.next01() * 2f
    }
}

/**
 * Port of GobHvM_Enemy: enemy tanks, turrets, planes and the enemy base.
 */
class OEnemyMach(world: OWorld) : OMach(world) {
    private var stopDelay = 0f
    private var nextAttackCheck = 0f
    var spawner: OSpawner? = null

    init {
        this.enemy = true
        this.machType = 1
        this.moveSpeed = 0.3f
        this.rotSpeed = 30f
        this.stopDelay = world.time + ORandom.next01() + 0.5f
    }

    /** -[GobHvM_Enemy tick] */
    override fun tick() {
        if (this.hp >= 1 && this.spStatusFlag and 2 == 0) {
            this.processAiAttack()
            when (this.machType) {
                1 -> this.processAiVehicle()
                2 -> this.processAiAirCraft()
            }
        }
        super.tick()
    }

    /**
     * -[GobHvM_Enemy processAI_Vehicle]: steps 160 pixels down the map (16 of side jitter, within 110 of the
     * middle) every 1 to 3 seconds, and stops for good 0.8 of its range above the player's line.
     */
    private fun processAiVehicle() {
        val now = this.world.time
        if (now <= this.stopDelay || (this.target != null && this.moveToTarget)) return
        // unlike the player's aiMove, the side jitter is NOT scaled by deviceScale (on iPhone it is 32 points
        // wide, twice as wide for the map); the side limits and the step are
        val ds = this.world.deviceScale
        var x = this.pos.x + (ORandom.next01() * 32f + -16f)
        if (x < ds * -110f) x = ds * -110f
        else if (x > ds * 110f) x = ds * 110f
        var y = this.pos.y + ds * -160f
        val stopLine = this.targetRange * 0.8f - this.world.attackLineY
        if (y < stopLine) {
            y = stopLine
            this.stopDelay = now + 100000f
        } else {
            this.stopDelay = now + ORandom.next01() * 2f + 1f
        }
        this.setDestPos(x, y)
    }

    /** -[GobHvM_Enemy processAI_AirCraft] (the enemy planes are not used by the stages of version 1.0.3) */
    private fun processAiAirCraft() {
        this.processAiVehicle()
    }

    /**
     * -[GobHvM_Enemy processAI_Attack]: once a second, an enemy without a target takes the closest living
     * player machine in range (bases included), and chases it while it is above the player's line.
     */
    private fun processAiAttack() {
        if (this.target != null) return
        val now = this.world.time
        if (now <= this.nextAttackCheck) return
        var best = this.targetRange * this.targetRange
        for (player in this.world.players.toList()) {
            if (player.hp < 1) continue
            val d = this.distSq(player)
            if (d >= best) continue
            this.setTargetDirect(player)
            this.moveToTarget = player.pos.y > this.targetRange * -0.8f - this.world.attackLineY
            best = d
        }
        this.nextAttackCheck = now + 1f
    }

    /** -[GobHvM_Enemy checkObjectCollide] */
    override fun checkObjectCollide() {
        super.checkObjectCollide()
        if (this.machType == 2 || this.isBase) return
        for (other in this.world.enemies.toList()) {
            if (other === this || other.machType == 2 || other.isBase || other.hp < 1) continue
            this.onCollideObject(other)
        }
    }

    /** -[GobHvM_Enemy onCrash]: drops cells (and half the time Cr) worth Coin + up to a third more. */
    override fun onCrash() {
        super.onCrash()
        val info = this.info
        if (info != null && ORandom.next() % 100 < info.coinRate) {
            this.drop("001")
            if (ORandom.next() and 1 == 0) this.drop("000")
        }
        val keep = this.parts.firstOrNull()
        this.parts.forEach { it.layer = 1 }
        this.parts.retainAll { it === keep }
        this.world.killEnemy(this)
        this.crashTime = this.world.time + 3f + ORandom.next01() * 2f
    }

    private fun drop(prefix: String) {
        val coin = this.info?.coin ?: return
        // Cr drops are raised by the Cr research upgrade (global CrResearch value)
        val research = if (prefix == "000") this.world.crResearch else 1f
        val value = ((coin + ORandom.next01() * (coin / 3f)) * research).toInt()
        val code = prefix + when {
            value >= 2000 -> "05"
            value >= 1000 -> "04"
            value >= 500 -> "03"
            value > 49 -> "02"
            else -> "01"
        }
        val item = origData.item(code) ?: return
        val drop = OFieldItem(this.world, code, item)
        drop.pos.set(this.pos)
        drop.value = value
        this.world.items.add(drop)
    }
}

/**
 * Port of GobFieldItem: a dropped cell or Cr pickup. It bursts out, slows down, and every half second looks
 * for a living bipod unit within a range that grows from 100 to 400 pixels; it then flies to that unit.
 * It disappears after 180 seconds if nobody picks it up.
 */
class OFieldItem(val world: OWorld, val code: String, val item: Map<String, String>) {
    val pos = Vec()
    private val vel = Vec()
    var value = 0
    var picker: OPlayerMach? = null
    var removed = false
    // -[GobFieldItem initWithItem:]: the search range is scaled by deviceScale (the burst speed below is not)
    private var checkLen = world.deviceScale * 100f
    private val maxCheckLen = world.deviceScale * 400f
    private val incLen = world.deviceScale * 10f
    private var checkTime = 0f
    private val createTime = world.time
    var rotate = 0f
    var scale = 0.5f
    var alpha = 1f
    val iconRotate = ORandom.next01() + ORandom.next01() - 1f
    val icon: Int = item["Icon"]?.toIntOrNull() ?: 0
    val iconScale = if (item["Type"] == "Coin" || item["Type"] == "Mineral") 1f else 0.5f

    init {
        // cos and sin in double precision, like the original's cos()/sin() calls
        val angle = ORandom.next01() * PI * 2f
        val speed = (ORandom.next01() * 4f + 3f).toDouble()
        this.vel.set(
            (kotlin.math.cos(angle.toDouble()) * speed).toFloat(),
            (kotlin.math.sin(angle.toDouble()) * speed).toFloat()
        )
    }

    fun tick() {
        if (this.removed) return
        val picker = this.picker
        if (picker != null) {
            this.vel.x += ((picker.pos.x - this.pos.x) * 0.05f - this.vel.x) / 10f
            this.vel.y += ((picker.pos.y - this.pos.y) * 0.05f - this.vel.y) / 10f
            this.pos.x += this.vel.x
            this.pos.y += this.vel.y
            if (absf(picker.pos.x - this.pos.x) < 20f && absf(picker.pos.y - this.pos.y) < 20f) {
                picker.pickupItem(this.item, this.value)
                this.removed = true
                return
            }
        } else {
            this.vel.x = if (this.vel.x != 0f && absf(this.vel.x) > 0.01f) this.vel.x + (0f - this.vel.x) / 7f else 0f
            this.vel.y = if (this.vel.y != 0f && absf(this.vel.y) > 0.01f) this.vel.y + (0f - this.vel.y) / 7f else 0f
            this.pos.x += this.vel.x
            this.pos.y += this.vel.y
        }
        val now = this.world.time
        if (this.picker == null && now - this.checkTime > 0.5f) {
            if (this.checkLen < this.maxCheckLen) this.checkLen += this.incLen
            for (player in this.world.players) {
                if (player.machType != 0 || player.hp < 1 || player !is OPlayerMach) continue
                if (absf(player.pos.x - this.pos.x) < this.checkLen && absf(player.pos.y - this.pos.y) < this.checkLen) {
                    this.picker = player
                    break
                }
            }
            if (this.picker == null && now - this.createTime > 180f) this.removed = true
            this.checkTime = now
        }
        this.rotate = ORandom.next01() * PI * 2f
        this.scale = sinf(now * 10f) * 0.01f + 0.5f
        this.alpha = ORandom.next01() * 0.8f + 0.2f
    }

    /** -[GobFieldItem pickerDead:] */
    fun pickerDead(dead: OMach) {
        if (this.picker === dead) this.picker = null
    }
}

/** Port of QColVector: one edge of a wall polygon of the map. */
class OColVector(val origin: Vec, val second: Vec) {
    val dir = Vec()
    val normal = Vec()
    val colNormal = Vec()
    val length: Float

    init {
        val dx = second.x - origin.x
        val dy = second.y - origin.y
        this.length = kotlin.math.sqrt(dx * dx + dy * dy)
        this.dir.set(dx / this.length, dy / this.length)
        this.normal.set(this.dir.y, -this.dir.x)
        this.colNormal.set(this.normal)
    }

    /** -[QColVector setPrev:]: the edge's start is cut by the bisector of this edge and the previous one. */
    fun setPrev(prev: OColVector?) {
        val px = prev?.dir?.x ?: 0f
        val py = prev?.dir?.y ?: 0f
        val x = this.dir.x + px
        val y = this.dir.y + py
        val len = kotlin.math.sqrt(x * x + y * y)
        if (len > 0f) this.colNormal.set(x / len, y / len)
    }

    /** -[QColVector checkCollide:ColRadius:]: how far a circle overlaps the edge, or 0. */
    fun checkCollide(p: Vec, radius: Float): Float {
        val qx = p.x - this.origin.x
        val qy = p.y - this.origin.y
        if (dot(this.dir.x, this.dir.y, qx, qy) > this.length + radius) return 0f
        if (dot(this.colNormal.x, this.colNormal.y, qx, qy) < 0f) return 0f
        return maxOf(0f, radius - absf(dot(this.normal.x, this.normal.y, qx, qy)))
    }
}

/**
 * Port of GobEnemySpawner (with the world's processEnemyGen in [OWorld]): sends one enemy of a spawn
 * entry at a time, Dly x 0.5 to 1 seconds apart, from 220 pixels either side of the enemy base.
 */
class OSpawner(val world: OWorld, val name: String, var count: Int, val delay: Float) {
    private var nextTime = world.time
    var done = false

    /** -[GobEnemySpawner initWithSpawnInfo:]: the first enemy comes at [time] (timed rows, waves). */
    fun startAt(time: Float) {
        this.nextTime = time
    }

    /** -[GobEnemySpawner tick]: only while the stage is being played. */
    fun tick() {
        if (this.done) return
        if (this.world.time <= this.nextTime || this.world.outcome != null) return
        // -[GobEnemySpawner tick]: 220 * deviceScale either side of the middle, 32 * deviceScale above the top
        val ds = this.world.deviceScale
        val side = ds * 220f
        this.world.spawnEnemy(this.name, ORandom.next01() * (side + side) - side, this.world.mapHalfLen + ds * 32f, this)
        this.count -= 1
        if (this.count <= 0) this.done = true
        this.nextTime = this.world.time + this.delay * (0.5f + ORandom.next01() * 0.5f)
    }
}
