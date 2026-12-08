package fr.mesabloo.heavymachdefense.orig

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable

/**
 * The radar (mini-map) at the top left of the battle: -[DlgRadar init], -[DlgRadar draw],
 * -[DlgRadar drawMapMark:X:Y:] and -[DlgRadar setCamBottom:Top:].
 *
 * Its position is the node's: [x], [y] in screen units. Everything inside is in the original's points from that
 * position, times [OGfx.unitsPerPoint].
 *
 * @param world the battle whose units it shows
 * @param camera the visible part of the map, bottom and top, in world points (-[GobWorld validCamPos] /
 *   -[GobWorld setUIPos:] pass camPos - camCenter + camBottomMargin and camPos + camCenter)
 */
class ORadar(private val world: OWorld, private val camera: () -> Pair<Float, Float>) : Actor() {
    private companion object {
        /** -[DlgRadar init]: _mapScale = 0.125 (radar points per world point). */
        const val MAP_SCALE = 0.125f

        /** -[DlgRadar draw]: units whose radar y is outside this are not marked. */
        const val MARK_LIMIT = 128f

        /** -[QobLine initTexWidth:Len:MaxBlocks:] for the camera lines: 2 points wide, the texture repeats every 16. */
        const val LINE_WIDTH = 2f
        const val LINE_TEX_LEN = 16f
    }

    // -[DlgRadar init]: RaderBG (not on iPad) at y = 0.5, RaderMark split 8 x 1, and 4 lines of MovePath with
    // blend type 2
    private val background = if (ODevice.isPad) null else OGfx.tile("RaderBG")
    private val marks = OGfx.tile("RaderMark", 8, 1)
    private val line = OGfx.tile("MovePath")

    private val u = OGfx.unitsPerPoint

    init {
        this.touchable = Touchable.disabled
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        this.background?.let { OGfx.draw(batch, it, 0, this.x, this.y + 0.5f * this.u) }
        this.drawCamLines(batch)
        this.drawMarks(batch)
        OGfx.resetBlend(batch)
        batch.setColor(1f, 1f, 1f, 1f)
    }

    /** -[DlgRadar setCamBottom:Top:]: the visible part of the map as a box, 32 * deviceScale points wide. */
    private fun drawCamLines(batch: Batch) {
        val tile = this.line ?: return
        val (bottom, top) = this.camera()
        val x2 = this.world.deviceScale * 32f
        val x1 = -x2
        // (int)(mapScale * y + 1)
        val yb = (MAP_SCALE * bottom + 1f).toInt().toFloat()
        val yt = (MAP_SCALE * top + 1f).toInt().toFloat()
        this.drawLine(batch, tile, x1, yb, x2, yb)
        this.drawLine(batch, tile, x1, yt, x2, yt)
        this.drawLine(batch, tile, x1, yt, x1, yb)
        this.drawLine(batch, tile, x2, yt, x2, yb)
    }

    /**
     * -[QobLine setLineX1:Y1:X2:Y2:] and -[QobLine draw]: a strip [LINE_WIDTH] wide from (x1, y1) to (x2, y2), in
     * blocks of [LINE_TEX_LEN] points (the last one shorter). The texture runs across the width (s from 0 to maxS)
     * and along each block t goes from maxT to 0 and back on the next (ping-pong), the last vertex pair at the
     * fraction of a block that is left. Every vertex is white, alpha 1. Drawn as a triangle strip with blend type 2.
     */
    private fun drawLine(batch: Batch, tile: OTile, x1: Float, y1: Float, x2: Float, y2: Float) {
        val dx = x2 - x1
        val dy = y2 - y1
        val length = kotlin.math.sqrt(dx * dx + dy * dy)
        val nx = dx / length
        val ny = dy / length
        val blocks = (length / LINE_TEX_LEN).toInt()
        val rest = (length.toDouble() % LINE_TEX_LEN.toDouble()).toFloat()
        val maxS = 1f
        val maxT = 1f
        val lastT = maxT * (rest / LINE_TEX_LEN)
        // perpendicular half widths
        val hx = ny * LINE_WIDTH * 0.5f
        val hy = nx * LINE_WIDTH * 0.5f

        // the strip's vertex pairs: (x - hx, y + hy) with s = 0 and (x + hx, y - hy) with s = maxS
        val count = blocks + 2
        val ax = FloatArray(count); val ay = FloatArray(count)
        val bx = FloatArray(count); val by = FloatArray(count)
        val t = FloatArray(count)
        var px = 0f
        var py = 0f
        for (k in 0 until count) {
            ax[k] = px - hx; ay[k] = py + hy
            bx[k] = px + hx; by[k] = py - hy
            t[k] = if (k % 2 == 0) {
                if (k == blocks + 1) lastT else maxT
            } else {
                if (k == blocks + 1) 1f - lastT else 0f
            }
            val step = if (k < blocks) LINE_TEX_LEN else rest
            px += nx * step
            py += ny * step
        }
        // -[QobLine draw] needs at least 2 vertex pairs (lastPos >= 2), which count always is
        if (count < 2 || length <= 0f) return

        OGfx.setBlend(batch, OBlend.ADD)
        val white = com.badlogic.gdx.graphics.Color.WHITE_FLOAT_BITS
        val ox = this.x + x1 * this.u
        val oy = this.y + y1 * this.u
        val quad = FloatArray(20)
        for (k in 0 until count - 1) {
            fun put(i: Int, x: Float, y: Float, s: Float, tt: Float) {
                quad[i * 5] = ox + x * this.u
                quad[i * 5 + 1] = oy + y * this.u
                quad[i * 5 + 2] = white
                quad[i * 5 + 3] = s
                quad[i * 5 + 4] = tt
            }
            put(0, ax[k], ay[k], 0f, t[k])
            put(1, bx[k], by[k], maxS, t[k])
            put(2, bx[k + 1], by[k + 1], maxS, t[k + 1])
            put(3, ax[k + 1], ay[k + 1], 0f, t[k + 1])
            batch.draw(tile.texture, quad, 0, 20)
        }
    }

    /** -[DlgRadar draw]: a mark for every unit, ours then the enemy's (tiles 0 and 1, bases 2 and 3). */
    private fun drawMarks(batch: Batch) {
        val tile = this.marks ?: return
        OGfx.setBlend(batch, OBlend.NORMAL)
        for (mach in this.world.players) this.drawMark(batch, tile, mach, if (mach.isBase) 2 else 0)
        for (mach in this.world.enemies) this.drawMark(batch, tile, mach, if (mach.isBase) 3 else 1)
    }

    /** -[DlgRadar drawMapMark:X:Y:], for a unit whose radar y is within ±128. */
    private fun drawMark(batch: Batch, tile: OTile, mach: OMach, tileNo: Int) {
        val my = mach.pos.y * MAP_SCALE
        if (my < -MARK_LIMIT || my > MARK_LIMIT) return
        val mx = mach.pos.x * MAP_SCALE
        // the tile number is kept below tileCnt; the mark is the tile's size (halved for retina images, which
        // OGfx.draw does)
        OGfx.draw(batch, tile, tileNo.coerceAtMost(tile.splitX * tile.splitY - 1), this.x + mx * this.u, this.y + my * this.u)
    }
}
