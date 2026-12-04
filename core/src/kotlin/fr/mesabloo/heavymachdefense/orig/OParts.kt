package fr.mesabloo.heavymachdefense.orig

/**
 * Port of GobMachParts: one image of a machine, attached by its pivot (socket 0) to a socket of its base part.
 *
 * Positions are in the machine's frame (before the machine is placed): -[GobMachParts getSocketPos:] adds up
 * the socket offsets from the root down, with no rotation; -[GobMachParts refreshRotationPos] then turns the
 * part's base point by the base part's angle and the part's own offsets by its own angle.
 */
class OParts(val mach: OMach, val name: String, val info: PartsInfo) {
    var baseParts: OParts? = null
        private set
    var baseSocket = 0
        private set
    /** Where this part's pivot sits in the machine's (unturned) frame; fixed when attached. */
    private val basePos = Vec()
    /** The image centre relative to the machine, recomputed every frame. */
    val rotPos = Vec()
    /** Extra offset in the part's own turned frame (feet stepping, body sway, recoil). */
    val addPos = Vec()
    var rotate = 0f
    /** Image scale (feet and body grow a little while stepping). */
    var scale = 1f
    var useBaseRot = true
    /** 2 for the right weapon of a pair: the image is flipped vertically, and so are its sockets. */
    var reverse = 0
    /** Shadow offset: 4, 2 for feet, 0 for planes and bots (-[GobMachParts setPartsInfo:] / setHvMach:). */
    var shadowLen = 4f
    var curMuzzle = 1
    var layer = 0
    val controllers = mutableListOf<OWeaponController>()
    val tile: OTile? = this.info.image?.let { OGfx.tile(it, this.info.split[0], this.info.split[1]) }
    val tileNo: Int = this.info.cell

    init {
        if (this.info.type == 2) this.shadowLen = 2f
        if (this.info.type == 7) this.useBaseRot = false
        if (this.mach.machType == 2 || this.mach.machType == 5) this.shadowLen = 0f
    }

    /** -[GobMachParts setBaseParts:Socket:] (called by setChildParts:Socket: on the base part). */
    fun attachTo(base: OParts?, socket: Int) {
        this.baseParts = base
        this.baseSocket = socket
        this.rotPos.set(this.socketPos(0))
        this.basePos.set(base?.socketPos(socket) ?: Vec())
    }

    /** -[GobMachParts getSocketPos:], in the machine's unturned frame. */
    fun socketPos(index: Int): Vec {
        val base = this.baseParts?.socketPos(this.baseSocket) ?: Vec()
        val s0 = this.info.socket(0) ?: return base
        val sign = if (this.reverse != 0) -1f else 1f
        if (index == 0) {
            return Vec(base.x - s0[0], base.y - sign * s0[1])
        }
        val s = this.info.socket(index) ?: return base
        return Vec(base.x + (s[0] - s0[0]), base.y + sign * (s[1] - s0[1]))
    }

    /** -[GobMachParts setNextMuzzle]: cycles through sockets 1 .. socketCnt - 1. */
    fun nextMuzzle() {
        this.curMuzzle += 1
        if (this.curMuzzle >= this.info.sockets.size) this.curMuzzle = 1
    }

    /**
     * -[GobMachParts getMuzzlePos]: the current muzzle relative to the machine. Like the original, this is
     * the image centre plus the muzzle socket measured from the pivot.
     */
    fun muzzlePos(): Vec {
        if (this.info.sockets.size <= 1) return Vec()
        val s0 = this.info.socket(0)!!
        val sm = this.info.socket(this.curMuzzle) ?: return Vec()
        val dx = sm[0] - s0[0]
        val dy = if (this.reverse != 0) s0[1] - sm[1] else sm[1] - s0[1]
        val c = cosf(-this.rotate)
        val s = sinf(-this.rotate)
        return Vec(this.rotPos.x + dot(c, s, dx, dy), this.rotPos.y + cross(c, s, dx, dy))
    }

    fun setAddPosX(x: Float) { this.addPos.x = x }
    fun setAddPosY(y: Float) { this.addPos.y = y }

    /** -[GobMachParts refreshRotationPos] */
    fun refreshRotationPos() {
        val baseRot = this.baseParts?.rotate ?: this.mach.rotate
        if (this.useBaseRot) this.rotate = baseRot
        var c = cosf(-baseRot)
        var s = sinf(-baseRot)
        this.rotPos.set(dot(c, s, this.basePos.x, this.basePos.y), cross(c, s, this.basePos.x, this.basePos.y))
        c = cosf(-this.rotate)
        s = sinf(-this.rotate)
        if (this.addPos.x != 0f || this.addPos.y != 0f) {
            this.rotPos.x += dot(c, s, this.addPos.x, this.addPos.y)
            this.rotPos.y += cross(c, s, this.addPos.x, this.addPos.y)
        }
        val s0 = this.info.socket(0) ?: floatArrayOf(0f, 0f)
        val s0y = if (this.reverse != 0) -s0[1] else s0[1]
        this.rotPos.x -= dot(c, s, s0[0], s0y)
        this.rotPos.y -= cross(c, s, s0[0], s0y)
    }

    /** -[GobMachParts tick] */
    fun tick() {
        this.refreshRotationPos()
        if (this.info.type == 7) {
            this.rotate += 0.2f
            if (this.rotate > TWO_PI) this.rotate -= TWO_PI
        }
        this.controllers.forEach { it.tick() }
    }
}
