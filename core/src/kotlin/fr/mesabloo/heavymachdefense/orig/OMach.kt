package fr.mesabloo.heavymachdefense.orig

import kotlin.math.min
import kotlin.math.sqrt

/** Port of SpDamageInfo: a lasting effect of a railgun (burn) or EMP (paralysis) hit. */
class SpDamage(val key: String, val type: Int, val delayTime: Float, var endTime: Float, val damage: Float, var dmgTime: Float)

/**
 * Port of GobHvMach: anything with parts and hit points (units, enemies, turrets, bases, builder bots).
 * Subclasses port GobHvM_Player and GobHvM_Enemy.
 */
abstract class OMach(val world: OWorld) {
    val pos = Vec()
    /** The machine's heading in radians (0: facing right, pi/2: up the map). */
    var rotate = 0f
    var hp = 256
    var hpMax = 0
    /** 0 bipod, 1 vehicle, 2 aircraft, 3 turret, 4 train, 5 bot (-[GobHvMach processMove]). */
    var machType = 0
    var radius = 0f
    var scale = 1f
    var speed = 0f
    var moveSpeed = 0.6f
    var rotSpeed = 30f
    var spdPoint = 0
    var atkPoint = 0

    /** 0 idle, 1 moving, 2 crashed (-[GobHvMach setDestPosX:Y:], onCrash). */
    var machState = 0
    // TMoveInfo
    var moveStop = false
    val dest = Vec()
    var walkState = 0
    var walkSide = 0
    var curStep = 0f
    var bodyPos = 0f
    var stepSize = 10f
    var stepFoot: OParts? = null
    var otherFoot: OParts? = null

    val dir = Vec()
    var target: OMach? = null
        private set
    var targetRange = 0f
    var moveToTarget = false
    var weaponReady = false
    var isBase = false
    var enemy = false
    var uiModel = false
    var show = true
    var removed = false
    var layer = 0
    var name = ""
    var info: MachInfo? = null

    val parts = mutableListOf<OParts>()
    var partsBase: OParts? = null
    var partsBody: OParts? = null
    var partsFootL: OParts? = null
    var partsFootR: OParts? = null
    var partsWpnL: OParts? = null
    var partsWpnR: OParts? = null
    var partsBtm: OParts? = null
    var partsEtc: OParts? = null

    var spStatusFlag = 0
    var spAttackFlag = 0
    val listSpStatus = linkedMapOf<String, SpDamage>()
    private var spDmgCheckTime = 0f

    val dashVel = Vec()
    private val dashPos = Vec()
    private var collideCheckTime = 0f
    private var targetCheckTime = 0f
    var currentCol: OColVector? = null
    var prevCol: OColVector? = null
    var crashTime = 0f

    // ---------------------------------------------------------------- building

    /** -[GobHvMach makeMachFromName:]: the MachInfo part tree, stats from MachList and a random heading. */
    fun makeMachFromName(name: String): Boolean {
        val info = origData.machs[name] ?: return false
        this.info = info
        this.name = name
        this.hp = info.hp
        this.hpMax = info.hp
        this.machType = info.type
        this.radius = info.radius.toFloat()
        this.moveSpeed = info.speed
        this.spdPoint = (info.speed / 0.0166f).toInt()
        info.tree.forEach { this.decodeChunk(it, null) }
        if (!this.uiModel) this.setDir(ORandom.next01() * TWO_PI)
        return true
    }

    /** -[GobHvMach decodeChunk:Data:Pos:] */
    private fun decodeChunk(node: MachTreeNode, base: OParts?) {
        val partsInfo = origData.parts[node.part] ?: return
        val parts = this.addParts(node.part, partsInfo)
        parts.attachTo(base, node.socket)
        // Original decodeChunk calls setZOrder: with payload byte 25 (0x14be2–0x14bf2).
        // All 332 attachment records in v1.0.3 have this value set to zero.
        parts.layer = node.flag
        if (partsInfo.type == 4) {
            origData.weapons[node.part]?.let { weapon ->
                if (!this.uiModel) parts.controllers.add(OWeaponAI(this, parts, weapon))
                parts.useBaseRot = false
                this.atkPoint = weaponAtkPoint(weapon)
                this.targetRange = weapon.shotRange.toFloat()
                if (weapon.wpnType == 3) this.spAttackFlag = this.spAttackFlag or 1
            }
        } else if (partsInfo.type == 3) {
            this.partsBody = parts
        }
        node.children.forEach { this.decodeChunk(it, parts) }
    }

    /** -[GobHvMach addParts:] */
    fun addParts(name: String, info: PartsInfo): OParts {
        val parts = OParts(this, name, info)
        parts.rotate = this.rotate
        this.parts.add(parts)
        return parts
    }

    /** -[GobHvM_Player setParts:partsType:] (0 base, 1 bottom, 2 feet, 3 body, 4 weapons, 7 extra). */
    fun setParts(name: String, partsType: Int) {
        val info = origData.parts[name] ?: return
        fun replace(old: OParts?): OParts {
            old?.let { this.parts.remove(it) }
            return this.addParts(name, info).also { it.rotate = this.rotate; it.useBaseRot = false }
        }
        when (partsType) {
            0 -> {
                val p = replace(this.partsBase)
                this.partsBase = p
                p.attachTo(null, 0)
                this.partsBtm?.attachTo(p, 3)
                this.partsFootL?.attachTo(p, 1)
                this.partsFootR?.attachTo(p, 2)
                this.partsBody?.attachTo(p, 3)
            }
            1 -> {
                val p = replace(this.partsBtm)
                this.partsBtm = p
                this.partsBase?.let { p.attachTo(it, 1) }
            }
            2 -> {
                val left = replace(this.partsFootL)
                this.partsFootL = left
                this.partsBase?.let { left.attachTo(it, 1) }
                val right = replace(this.partsFootR)
                this.partsFootR = right
                this.partsBase?.let { right.attachTo(it, 2) }
            }
            3 -> {
                val p = replace(this.partsBody)
                this.partsBody = p
                this.partsBase?.let { p.attachTo(it, 3) }
            }
            4 -> {
                val weapon = origData.weapons[name]
                val left = replace(this.partsWpnL)
                this.partsWpnL = left
                this.partsBody?.let { left.attachTo(it, 1) }
                if (weapon != null && !this.uiModel) {
                    left.controllers.add(OWeaponAI(this, left, weapon).also { it.isUiWpnL = true; it.setReload() })
                    this.atkPoint = weaponAtkPoint(weapon)
                    this.targetRange = weapon.shotRange.toFloat()
                    if (weapon.wpnType == 3) this.spAttackFlag = this.spAttackFlag or 1
                }
                val right = replace(this.partsWpnR)
                right.reverse = 2
                this.partsWpnR = right
                this.partsBody?.let { right.attachTo(it, 2) }
                if (weapon != null && !this.uiModel) {
                    right.controllers.add(OWeaponAI(this, right, weapon).also { it.isUiWpnR = true; it.setReload() })
                }
            }
            7 -> {
                val p = replace(this.partsEtc)
                this.partsEtc = p
                this.partsBody?.let { p.attachTo(it, 3) }
            }
        }
    }

    // ---------------------------------------------------------------- commands

    /** -[GobHvMach setTarget:] */
    fun setTarget(target: OMach?) {
        this.target = if (target != null && target.hp <= 0) null else target
    }

    /** Sets the target without the checks of setTarget: (what the enemy AI does). */
    fun setTargetDirect(target: OMach?) {
        this.target = target
    }

    /** -[GobHvMach setDestPosX:Y:] */
    fun setDestPos(x: Float, y: Float) {
        this.dest.set(x, y)
        this.machState = 1
        if (this.walkState == 0) this.walkState = 1
    }

    /** -[GobHvMach setDir:] */
    fun setDir(dir: Float) {
        this.rotate = dir
        this.partsBody?.rotate = dir
        this.partsFootL?.rotate = dir
        this.partsFootR?.rotate = dir
    }

    fun setDashVel(x: Float, y: Float) {
        this.dashVel.set(x, y)
    }

    fun addPos(x: Float, y: Float) {
        this.pos.x += x
        this.pos.y += y
    }

    fun subPos(x: Float, y: Float) {
        this.pos.x -= x
        this.pos.y -= y
    }

    fun spStatusFlagOf() = this.spStatusFlag

    // ---------------------------------------------------------------- frame

    /** -[GobHvMach tick] (subclasses run their AI first, then call this) */
    open fun tick() {
        if (!this.show || this.removed) return
        if (this.machState == 2) this.processCrash()
        else if (this.machState <= 1) this.processMove()

        if (!this.uiModel && this.machState != 2) {
            if (this.hpMax == 0) this.hpMax = this.hp
            val percent = if (this.hpMax > 0) this.hp * 100 / this.hpMax else 100
            if (percent <= 79) {
                val chance = if (this.hpMax > 0) 200 * this.hp / this.hpMax + 10 else 10
                if (ORandom.next() % chance == 0) this.smoke(0.7f, 0.2f)
            }
            this.processSpDamage()
        }
        this.parts.toList().forEach { it.tick() }
    }

    /**
     * The puff of Efx_Smoke a damaged machine gives off (-[GobHvMach tick]). Unlike the wreck's smoke in
     * [processCrash], nothing here is scaled by deviceScale.
     */
    private fun smoke(liveTime: Float, scaleBase: Float) {
        val p = this.world.freeParticle() ?: return
        p.blendType = OBlend.NORMAL
        p.liveTime = liveTime
        p.setTile(OGfx.tile("Efx_Smoke"), 0)
        p.setScale(ORandom.next01() * 0.2f + scaleBase)
        p.scaleVel = ORandom.next01() * 0.003f + 0.001f
        p.rotate = ORandom.next01() * TWO_PI
        p.rotVel = ORandom.next01() * 0.02f
        p.vel.set(-0.5f - ORandom.next01() * 0.1f, ORandom.next01() * 0.1f + scaleBase)
        val r = this.radius * 0.5f
        p.pos.set(
            this.pos.x + (ORandom.next01() * (r + r) - r),
            this.pos.y + (ORandom.next01() * (r + r) - r)
        )
        p.setTileAni(16)
        p.start()
    }

    /** -[GobHvMach processCrash]: a wreck smokes, then explodes after its crash time. */
    private fun processCrash() {
        if (ORandom.next() % 20 == 0) {
            this.world.freeParticle()?.let { p ->
                p.blendType = OBlend.NORMAL
                p.liveTime = 1f
                p.setTile(OGfx.tile("Efx_Smoke"), 0)
                p.setScale(ORandom.next01() * 0.4f + 0.4f)
                p.scaleVel = ORandom.next01() * 0.005f + 0.001f
                p.rotate = ORandom.next01() * TWO_PI
                p.rotVel = ORandom.next01() * 0.02f
                // the wreck's smoke drifts at a speed scaled by deviceScale
                val ds = this.world.deviceScale
                val vx = -0.5f - ORandom.next01() * 0.1f
                val vy = ORandom.next01() * 0.1f + 0.2f
                p.vel.set(vx * ds, vy * ds)
                val r = this.radius * 0.3f
                p.pos.set(
                    this.pos.x + (ORandom.next01() * (r + r) - r),
                    this.pos.y + (ORandom.next01() * (r + r) - r)
                )
                p.setTileAni(16)
                p.start()
            }
        }
        if (this.world.time > this.crashTime) {
            this.world.freeParticle()?.let { p ->
                p.blendType = OBlend.NORMAL
                p.liveTime = 1f
                p.setTile(OGfx.tile("Efx_ExplodeNPC"), 0)
                p.pos.set(this.pos)
                p.setTileAni(16)
                p.setScale(1f)
                p.start()
            }
            OSound.play(14, this.world.soundGain(this.pos))
            this.onDestroy()
        }
    }

    open fun onDestroy() {
        this.removed = true
    }

    /** -[GobHvMach processMove] */
    private fun processMove() {
        when (this.machType) {
            0 -> this.processMoveBipod()
            1 -> this.processMoveVehicle()
            2, 5 -> this.processMoveAirCraft()
            else -> {}
        }
        if (this.uiModel) return

        if (this.dashVel.x != 0f || this.dashVel.y != 0f) {
            val dx = this.dashPos.x - this.pos.x
            val dy = this.dashPos.y - this.pos.y
            if (dx * dx + dy * dy > 800f) {
                this.dashPos.set(this.pos)
                this.world.freeParticle()?.let { p ->
                    p.setTile(OGfx.tile("Efx_Dash"), 0)
                    p.liveTime = 0.2f
                    p.blendType = OBlend.ADD
                    p.rotate = atan2f(this.dashVel.y * 10f, this.dashVel.x * 10f)
                    p.setScale(0.5f)
                    p.scaleVel = 0.05f
                    p.pos.set(this.pos)
                    p.start()
                }
            }
            this.addPos(this.dashVel.x, this.dashVel.y)
            this.dashVel.x = easyOut(this.dashVel.x, 0f, 8f, 0.01f)
            this.dashVel.y = easyOut(this.dashVel.y, 0f, 8f, 0.01f)
        }

        if (this.machType != 2 && this.world.time > this.collideCheckTime + 0.02f) {
            this.collideCheckTime = this.world.time
            this.checkObjectCollide()
        }

        val target = this.target ?: return
        if (this.world.time <= this.targetCheckTime + 0.5f) return
        if (this.spAttackFlag and 2 != 0) return
        if (this.moveToTarget) {
            val dx = target.pos.x - this.pos.x
            val dy = target.pos.y - this.pos.y
            val range = this.targetRange * 0.8f
            if (dx * dx + dy * dy < range * range) this.setDestPos(this.pos.x, this.pos.y)
            else this.setDestPos(target.pos.x, target.pos.y)
        }
        this.targetCheckTime = this.world.time
    }

    /** The heading toward the destination, turned along a wall the machine is pushing against. */
    private fun headingToDest(): Float {
        val dx = this.dest.x - this.pos.x
        val dy = this.dest.y - this.pos.y
        val col = this.currentCol
        if (col != null && dot(col.normal.x, col.normal.y, dx, dy) > 0f) {
            val along = atan2f(col.dir.y, col.dir.x)
            return if (dot(col.dir.x, col.dir.y, dx, dy) < 0f) along + 3.24159f else along - 0.1f
        }
        return atan2f(dy, dx)
    }

    /** -[GobHvMach processMove_Bipod] */
    private fun processMoveBipod() {
        if (this.machState == 1) {
            if (absf(this.pos.x - this.dest.x) <= 4f && absf(this.pos.y - this.dest.y) <= 4f) {
                this.bipodFootChange()
                this.machState = 0
            } else {
                when (this.walkState) {
                    1 -> {
                        val heading = this.headingToDest()
                        this.rotate = wrapToward(this.rotate, heading)
                        if (!this.moveStop || absf(this.rotate - heading) > 1f) this.walkState = 2
                        if (this.walkState == 2) {
                            this.rotate = if (this.rotate > heading) this.rotate - min(0.5f, this.rotate - heading)
                            else this.rotate + min(0.5f, heading - this.rotate)
                            this.bipodFootChange()
                        }
                    }
                    2 -> {
                        val heading = this.headingToDest()
                        this.rotate = wrapToward(this.rotate, heading)
                        this.rotate = if (this.rotate > heading) this.rotate - min(0.5f, this.rotate - heading)
                        else this.rotate + min(0.5f, heading - this.rotate)
                        this.bipodFootChange()
                    }
                    3 -> this.bipodStep()
                    4 -> this.bipodStop()
                }
            }
        } else {
            this.curStep += (0f - this.curStep) / 6f
        }

        // common to every frame
        this.bodyPos += (this.curStep - this.bodyPos) / 6f
        this.stepFoot?.setAddPosX(this.curStep - this.bodyPos)
        this.otherFoot?.setAddPosX(-this.bodyPos)
        this.speed = this.bodyPos - this.prevBodyPos
        this.prevBodyPos = this.bodyPos
        this.dir.set(cosf(this.rotate) * this.speed, sinf(this.rotate) * this.speed)
        this.addPos(this.dir.x, this.dir.y)

        this.aimParts()
    }

    private var prevBodyPos = 0f

    /** State 3: the moving foot swings forward to the next step. */
    private fun bipodStep() {
        val foot = this.stepFoot
        val body = this.partsBody
        if (foot != null) {
            // the stepping foot turns toward the machine's heading
            val from = wrapToward(foot.rotate, this.rotate)
            foot.rotate = from + (this.rotate - from) / 10f
            if (absf(foot.rotate - this.rotate) < 0.01f) foot.rotate = this.rotate
        }
        val target = this.stepSize
        if (absf(target - this.curStep) > 0.5f) this.curStep += (target - this.curStep) * 0.125f
        else {
            this.curStep = target
            this.walkState = 1
        }
        val lift = sinf(this.curStep / target * PI)
        foot?.scale = 1f + 0.2f * lift
        body?.scale = 1f + 0.04f * lift
        val sway = this.curStep * (if (this.walkSide != 0) -0.1f else 0.1f)
        body?.setAddPosY(sway)
        this.partsWpnL?.setAddPosY(sway)
        this.partsWpnR?.setAddPosY(sway)
    }

    /** State 4: the moving foot comes back under the body. */
    private fun bipodStop() {
        val foot = this.stepFoot
        if (foot != null) {
            val from = wrapToward(foot.rotate, this.rotate)
            foot.rotate = from + (this.rotate - from) / 12f
            if (absf(foot.rotate - this.rotate) < 0.01f) foot.rotate = this.rotate
        }
        this.curStep += (0f - this.curStep) * 0.0625f
    }

    /** -[GobHvMach bipodFootChange] */
    private fun bipodFootChange() {
        this.walkSide = if (this.walkSide == 0) 1 else 0
        this.stepFoot = if (this.walkSide == 0) this.partsFootL else this.partsFootR
        this.otherFoot = if (this.walkSide == 0) this.partsFootR else this.partsFootL
        this.curStep = this.stepFoot?.addPos?.x ?: 0f
        this.bodyPos = 0f
        this.prevBodyPos = 0f
        this.walkState = (if (this.moveStop) 1 else 0) + 3
    }

    /**
     * The end of -[GobHvMach processMove_Bipod]: the body turns toward the target (weapons follow it, closing in
     * on near targets), and the base part follows the heading.
     */
    private fun aimParts() {
        val body = this.partsBody ?: return
        val target = this.target
        if (target != null) {
            val angle = atan2f(target.pos.y - this.pos.y, target.pos.x - this.pos.x)
            body.rotate = wrapToward(body.rotate, angle)
            body.rotate += (angle - body.rotate) / 10f
            this.partsWpnL?.rotate = body.rotate
            this.partsWpnR?.rotate = body.rotate
            this.weaponReady = absf(angle - body.rotate) < 0.1f
            val dx = target.pos.x - this.pos.x
            val dy = target.pos.y - this.pos.y
            val distSq = dx * dx + dy * dy
            if (distSq < 20000f) {
                val toe = distSq / -80000f + 0.25f
                this.partsWpnL?.let { it.rotate -= toe }
                this.partsWpnR?.let { it.rotate += toe }
            }
            this.partsBase?.let { it.rotate += (this.rotate - it.rotate) / 10f }
        } else {
            body.rotate = wrapToward(body.rotate, this.rotate)
            body.rotate += (this.rotate - body.rotate) / 10f
            this.partsWpnL?.rotate = body.rotate
            this.partsWpnR?.rotate = body.rotate
            this.partsBase?.rotate = body.rotate
        }
    }

    /** -[GobHvMach processMove_Vehicle] */
    private fun processMoveVehicle() {
        if (this.machState != 1) return
        if (absf(this.pos.x - this.dest.x) <= 4f && absf(this.pos.y - this.dest.y) <= 4f) {
            this.machState = 0
            this.speed = 0f
            return
        }
        val heading = this.headingToDest()
        this.rotate = wrapToward(this.rotate, heading)
        this.rotate += (heading - this.rotate) / this.rotSpeed
        val dx = this.dest.x - this.pos.x
        val dy = this.dest.y - this.pos.y
        this.speed += if (dx * dx + dy * dy > 900f) (this.moveSpeed - this.speed) / 100f else (0.5f - this.speed) / 60f
        this.dir.set(cosf(this.rotate) * this.speed, sinf(this.rotate) * this.speed)
        this.addPos(this.dir.x, this.dir.y)
        if (ORandom.next() % 5 == 0) {
            // engine rumble
            this.addPos(ORandom.next01() - 0.5f, ORandom.next01() - 0.5f)
            this.scale = ORandom.next01() * 0.02f - 0.01f + 1f
        }
    }

    /** -[GobHvMach processMove_AirCraft] (planes and bots) */
    private fun processMoveAirCraft() {
        if (this.machState != 1) return
        if (absf(this.pos.x - this.dest.x) <= 4f && absf(this.pos.y - this.dest.y) <= 4f) {
            this.machState = 0
            return
        }
        val dx = this.dest.x - this.pos.x
        val dy = this.dest.y - this.pos.y
        val heading = atan2f(dy, dx)
        this.rotate = wrapToward(this.rotate, heading)
        this.rotate += (heading - this.rotate) / this.rotSpeed
        this.speed += if (dx * dx + dy * dy > 900f) (this.moveSpeed - this.speed) / 100f else (0.5f - this.speed) / 60f
        this.dir.set(cosf(this.rotate) * this.speed, sinf(this.rotate) * this.speed)
        this.addPos(this.dir.x, this.dir.y)
    }

    // ---------------------------------------------------------------- collisions

    /** -[GobHvMach checkObjectCollide]: pushes the machine out of the map's walls. */
    open fun checkObjectCollide() {
        this.changeCurrentCol(null)
        for (col in this.world.colListFromPos(this.pos)) {
            val depth = col.checkCollide(this.pos, 16f)
            if (depth == 0f) continue
            this.subPos(col.normal.x * depth, col.normal.y * depth)
            this.changeCurrentCol(col)
        }
    }

    fun changeCurrentCol(col: OColVector?) {
        this.prevCol = this.currentCol
        this.currentCol = col
    }

    /** -[GobHvMach onCollideObject:]: two machines push each other apart. */
    fun onCollideObject(other: OMach) {
        val sum = this.radius + other.radius
        val dx = this.pos.x - other.pos.x
        val dy = this.pos.y - other.pos.y
        if (absf(dx) >= sum || absf(dy) >= sum) return
        val lenSq = dx * dx + dy * dy
        if (lenSq == 0f || lenSq >= sum * sum) return
        val len = sqrt(lenSq)
        val push = (sum - len) * 0.3f
        val vx = dx / len * push
        val vy = dy / len * push
        when {
            this.info?.type == 3 -> other.subPos(vx, vy)
            other.info?.type == 3 -> this.addPos(vx, vy)
            else -> {
                this.addPos(vx * (this.radius / sum), vy * (this.radius / sum))
                other.subPos(vx * (other.radius / sum), vy * (other.radius / sum))
            }
        }
    }

    // ---------------------------------------------------------------- damage

    /** -[GobHvMach onDamage:From:] */
    open fun onDamage(damage: Int, from: OMach?) {
        this.hp -= damage
        if (this.hp <= 0) {
            this.hp = 0
            this.onCrash()
        } else if (this.target?.isBase == true) {
            this.setTarget(from)
        }
        OSound.play(8 + ORandom.next() % 3, this.world.hitSoundGain(this.pos))
    }

    /** -[GobHvMach onCrash] */
    open fun onCrash() {
        OSound.play(14, this.world.soundGain(this.pos))
        this.world.freeParticle()?.let { p ->
            p.blendType = OBlend.NORMAL
            p.liveTime = 1f
            p.setTile(OGfx.tile("Efx_ExplodeNPC"), 0)
            p.pos.set(this.pos)
            p.setTileAni(16)
            p.setScale(1f)
            p.start()
        }
        if (this.target != null) {
            this.setTarget(null)
            this.moveToTarget = false
        }
        this.machState = 2
    }

    /** -[GobHvMach addSpDamage:] */
    fun addSpDamage(info: SpDamage) {
        val existing = this.listSpStatus[info.key]
        if (existing == null) this.listSpStatus[info.key] = info
        else {
            existing.endTime = info.endTime
            existing.dmgTime = info.dmgTime
        }
        if ((existing ?: info).type == 4) {
            this.setTarget(null)
            this.setDestPos(this.pos.x, this.pos.y)
        }
    }

    /** -[GobHvMach processSpDamage]: railgun burns (flag 1) and EMP paralysis (flag 2). */
    private fun processSpDamage() {
        val now = this.world.time
        if (now <= this.spDmgCheckTime) return
        this.spStatusFlag = 0
        val ended = mutableListOf<String>()
        for (sp in this.listSpStatus.values.toList()) {
            when (sp.type) {
                3 -> this.spStatusFlag = this.spStatusFlag or 1
                4 -> this.spStatusFlag = this.spStatusFlag or 2
            }
            if (now > sp.endTime) {
                ended.add(sp.key)
                continue
            }
            if (sp.type == 3) {
                if (now > sp.dmgTime + sp.delayTime) {
                    this.plasmaPuff(0.3f, 1f)
                    sp.dmgTime = now
                    this.onDamage(sp.damage.toInt(), null)
                    OSound.play(15, this.world.soundGain(this.pos))
                }
            } else if (sp.type == 4) {
                if (now > sp.dmgTime + 0.5f) {
                    this.plasmaPuff(0.5f, 0.5f)
                    sp.dmgTime = now
                }
            }
        }
        ended.forEach { this.listSpStatus.remove(it) }
        this.spDmgCheckTime = now + 0.1f
    }

    private fun plasmaPuff(liveTime: Float, alpha: Float) {
        val p = this.world.freeParticle() ?: return
        p.liveTime = liveTime
        p.setTile(OGfx.tile("Efx_Plasma"), 0)
        p.pos.set(this.pos)
        p.rotate = ORandom.next01() * TWO_PI
        p.setTileAni(8)
        p.alpha = alpha
        p.maxAlpha = alpha
        p.start()
    }

    // ---------------------------------------------------------------- queries

    fun distSq(other: OMach): Float {
        val dx = other.pos.x - this.pos.x
        val dy = other.pos.y - this.pos.y
        return dx * dx + dy * dy
    }

    companion object {
        /** -[WeaponInfo calcAtkPoint]: damage per second, rounded: (int)(Dmg * ShtCnt / (ShtCnt * ShtDly + RldDly) + 0.5). */
        fun weaponAtkPoint(weapon: WeaponInfo): Int {
            // a zero cycle gives infinity (Int.MAX_VALUE) or NaN (0), as the ARM conversion does
            val cycle = weapon.shotCnt * weapon.shotDly + weapon.reloadDly
            return (weapon.dmg * weapon.shotCnt * (1f / cycle) + 0.5f).toInt()
        }
    }
}
