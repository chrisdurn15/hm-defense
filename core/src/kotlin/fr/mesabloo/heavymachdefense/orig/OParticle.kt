package fr.mesabloo.heavymachdefense.orig

/**
 * Port of QobParticle: the world keeps 256 of them (-[GobWorld refreshWorldObject]) and hands out a hidden
 * one with getFreeParticle; when all are in use, no effect is shown.
 */
class OParticle(private val world: OWorld) {
    var show = false
    var tile: OTile? = null
    var tileNo = 0
    val pos = Vec()
    val vel = Vec()
    var g = 0f
    var scaleX = 1f
    var scaleY = 1f
    var rotate = 0f
    var rotVel = 0f
    var scaleVel = 0f
    var easyOutScale = 0f
    var easyOutValue = 0f
    var velAdd = 0f
    var liveTime = 0f
    var tileAni = false
    var aniFrame = 0
    var startTime = 0f
    var blendType = OBlend.ADD
    var fadeOut = true
    var alpha = 1f
    var maxAlpha = 1f
    var layer = 5

    /** -[QobParticle reset] */
    fun reset() {
        this.tileNo = 0
        this.alpha = 1f
        this.maxAlpha = 1f
        this.pos.set(0f, 0f)
        this.vel.set(0f, 0f)
        this.g = 0f
        this.scaleX = 1f
        this.scaleY = 1f
        this.rotate = 0f
        this.rotVel = 0f
        this.scaleVel = 0f
        this.easyOutValue = 0f
        this.velAdd = 0f
        this.liveTime = 0f
        this.tileAni = false
        this.aniFrame = 0
        this.startTime = this.world.time
        this.blendType = OBlend.ADD
        this.fadeOut = true
        this.layer = 5
    }

    fun setTile(tile: OTile?, tileNo: Int) {
        this.tile = tile
        this.tileNo = tileNo
    }

    /** -[QobParticle setTileAni:]: play the tile's frames over the particle's life (and do not fade). */
    fun setTileAni(frames: Int) {
        this.tileAni = true
        this.aniFrame = frames
        this.fadeOut = false
    }

    fun setScale(scale: Float) {
        this.scaleX = scale
        this.scaleY = scale
    }

    fun start() {
        this.startTime = this.world.time
        this.show = true
    }

    /** -[QobParticle tick] and processFly */
    fun tick() {
        if (!this.show) return
        // processFly
        this.vel.y += this.g * -0.0166f
        this.pos.x += this.vel.x
        this.pos.y += this.vel.y
        this.rotate += this.rotVel
        if (this.velAdd != 0f) {
            this.vel.x += this.vel.x * this.velAdd
            this.vel.y += this.vel.y * this.velAdd
        }
        if (this.liveTime == 0f) return
        val elapsed = this.world.time - this.startTime
        if (elapsed >= this.liveTime) {
            this.show = false
            return
        }
        if (this.tileAni) this.tileNo = (elapsed / this.liveTime * this.aniFrame).toInt()
        if (this.fadeOut) this.alpha = (1f - elapsed / this.liveTime) * this.maxAlpha
        if (this.easyOutValue != 0f) {
            this.scaleX += (this.easyOutScale - this.scaleX) / this.easyOutValue
            this.scaleY += (this.easyOutScale - this.scaleY) / this.easyOutValue
        } else {
            this.scaleX += this.scaleVel
            this.scaleY += this.scaleVel
        }
    }
}
