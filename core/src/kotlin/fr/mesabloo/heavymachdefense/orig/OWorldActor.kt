package fr.mesabloo.heavymachdefense.orig

import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Touchable

/**
 * Draws an [OWorld] on the terrain (512 x 2048 screen units: the iPad's 512 x 2048 points, or the iPhone's
 * 256 x 1024 points at 2 units each), with the world's centre at the terrain's centre, in the original's layer
 * order: shadows, then each layer from 0 up.
 */
class OWorldActor(private val world: OWorld) : Actor() {
    companion object {
        const val OFFSET_X = 256f
        const val OFFSET_Y = 1024f
    }

    init {
        this.touchable = Touchable.disabled
        this.setBounds(0f, 0f, 512f, 2048f)
    }

    private class Entry(val layer: Int, val order: Int, val draw: (Batch) -> Unit)

    private val entries = mutableListOf<Entry>()

    /** World points to screen units. */
    private val u = OGfx.unitsPerPoint

    override fun draw(batch: Batch, parentAlpha: Float) {
        val ox = this.x + OFFSET_X
        val oy = this.y + OFFSET_Y
        val u = this.u
        this.entries.clear()
        var order = 0

        // shadows: each part's alpha silhouette in black, shadowLen right and down (-[GobMachParts setPartsInfo:])
        for (mach in this.world.enemies + this.world.players) {
            if (!mach.show || mach.removed) continue
            for (part in mach.parts) {
                val tile = part.tile ?: continue
                if (part.shadowLen == 0f) continue
                // -[GobMachParts setPartsInfo:]: the shadow is offset by shadowLen * deviceScale
                val shadow = part.shadowLen * this.world.deviceScale
                val x = mach.pos.x + part.rotPos.x + shadow
                val y = mach.pos.y + part.rotPos.y - shadow
                this.entries.add(Entry(-1, order++) { b ->
                    OGfx.draw(b, tile, part.tileNo, ox + x * u, oy + y * u, part.rotate, part.scale, part.scale,
                        1f, OBlend.NORMAL, part.reverse, 0f, 0f, 0f)
                })
            }
        }

        for (item in this.world.items) {
            if (item.removed) continue
            this.entries.add(Entry(0, order++) { b -> this.drawItem(b, item, ox, oy) })
        }

        for (trail in this.world.trails) {
            this.entries.add(Entry(5, order++) { b -> this.drawTrail(b, trail, ox, oy) })
        }

        for (mach in this.world.enemies + this.world.players) {
            if (!mach.show || mach.removed) continue
            for (part in mach.parts) {
                val tile = part.tile ?: continue
                val layer = if (mach.machState == 2) 1 else mach.layer
                this.entries.add(Entry(layer, order++) { b ->
                    OGfx.draw(b, tile, part.tileNo, ox + (mach.pos.x + part.rotPos.x) * u, oy + (mach.pos.y + part.rotPos.y) * u,
                        part.rotate, part.scale, part.scale, 1f, OBlend.NORMAL, part.reverse)
                })
            }
        }

        for (bullet in this.world.bullets) {
            if (bullet.removed) continue
            this.entries.add(Entry(5, order++) { b -> this.drawBullet(b, bullet, ox, oy) })
        }

        for (particle in this.world.particles) {
            if (!particle.show) continue
            val tile = particle.tile ?: continue
            this.entries.add(Entry(particle.layer, order++) { b ->
                OGfx.draw(b, tile, particle.tileNo, ox + particle.pos.x * u, oy + particle.pos.y * u, particle.rotate,
                    particle.scaleX, particle.scaleY, particle.alpha, particle.blendType)
            })
        }

        for (strike in this.world.strikes) {
            val tile = strike.tile ?: continue
            this.entries.add(Entry(7, order++) { b ->
                OGfx.draw(b, tile, 0, ox + strike.pos.x * u, oy + strike.pos.y * u, strike.rotate, strike.scale, strike.scale)
            })
        }

        this.entries.sortWith(compareBy<Entry> { it.layer }.thenBy { it.order })
        OGfx.resetBlend(batch)
        this.entries.forEach { it.draw(batch) }
        OGfx.resetBlend(batch)
        batch.setColor(1f, 1f, 1f, 1f)
    }

    /** -[GobFieldItem tick]: a flickering glow (Efx_Item2) with the item's icon on it. */
    private fun drawItem(batch: Batch, item: OFieldItem, ox: Float, oy: Float) {
        OGfx.tile("Efx_Item2")?.let {
            OGfx.draw(batch, it, 0, ox + item.pos.x * this.u, oy + item.pos.y * this.u, item.rotate, item.scale, item.scale, item.alpha, OBlend.ADD)
        }
        val sheet = item.icon / 1000
        val cell = item.icon - sheet * 1000 - 1
        OGfx.tile("Icon_$sheet", 4, 4)?.let {
            OGfx.draw(batch, it, cell, ox + item.pos.x * this.u, oy + item.pos.y * this.u, item.iconRotate, item.iconScale, item.iconScale)
        }
    }

    private fun drawBullet(batch: Batch, bullet: OBullet, ox: Float, oy: Float) {
        // flame and other effect sprites (Flame, Ion, Shotgun) travel with the bullet
        if (bullet.trail == null && bullet.effectShown) {
            bullet.effectTile?.let {
                OGfx.draw(batch, it, 0, ox + bullet.pos.x * this.u, oy + bullet.pos.y * this.u, bullet.rotate, 1f, 1f, 1f, OBlend.ADD)
            }
        }
        bullet.bulletTile?.let {
            OGfx.draw(batch, it, bullet.bulletTileNo, ox + bullet.pos.x * this.u, oy + bullet.pos.y * this.u, bullet.rotate,
                bullet.bulletScaleX, bullet.bulletScaleY)
        }
    }

    private val quad = FloatArray(20)

    /**
     * -[GobTrailEffect draw]: a triangle strip through every point's left and right vertices (the uncommitted
     * newest point included), with each point's alpha, additive; nothing until two points are committed.
     */
    private fun drawTrail(batch: Batch, trail: OTrail, ox: Float, oy: Float) {
        val tile = trail.tile ?: return
        if (trail.lastPos < 2) return
        OGfx.setBlend(batch, OBlend.ADD)
        val region = tile.region(0)
        val u = this.u
        val v = trail.vertices
        fun put(k: Int, x: Float, y: Float, a: Float, tu: Float, tv: Float) {
            this.quad[k * 5] = ox + x * u
            this.quad[k * 5 + 1] = oy + y * u
            this.quad[k * 5 + 2] = com.badlogic.gdx.graphics.Color.toFloatBits(1f, 1f, 1f, a.coerceIn(0f, 1f))
            this.quad[k * 5 + 3] = tu
            this.quad[k * 5 + 4] = tv
        }
        for (i in 0 until trail.lastPos) {
            val j = i + 1
            val vi = region.v + (region.v2 - region.v) * trail.texV[i]
            val vj = region.v + (region.v2 - region.v) * trail.texV[j]
            put(0, v[i * 4], v[i * 4 + 1], trail.alpha[i], region.u, vi)
            put(1, v[i * 4 + 2], v[i * 4 + 3], trail.alpha[i], region.u2, vi)
            put(2, v[j * 4 + 2], v[j * 4 + 3], trail.alpha[j], region.u2, vj)
            put(3, v[j * 4], v[j * 4 + 1], trail.alpha[j], region.u, vj)
            batch.draw(region.texture, this.quad, 0, 20)
        }
        batch.setColor(1f, 1f, 1f, 1f)
    }
}
