package fr.mesabloo.heavymachdefense.orig

import com.badlogic.gdx.graphics.g2d.Batch

/**
 * A number drawn with a digit sheet: -[QobImageFont initWithTile:], setPitch:, setAlignRate: and setNumber:.
 *
 * The digits go right to left from the node: the units digit at 0, each next one pitch (points, default the
 * tile's width, halved for retina) to the left; the whole number then moves right by
 * pitch * (digits - 1) * (1 - alignRate). So alignRate 1 ends the number on the node (its last digit centred there)
 * and 0 starts it there. A negative number is drawn as its absolute value.
 */
class OImageFont(private val tile: OTile, pitch: Float? = null, var alignRate: Float = 0f) {
    /** -[QobImageFont setPitch:]: like the default (the tile width), halved for a retina tile. */
    var pitch: Float = (pitch ?: tile.tileWidth) * (if (tile.retina) 0.5f else 1f)

    /** Draws [number] with its node at ([x], [y]) in screen units. */
    fun draw(batch: Batch, number: Long, x: Float, y: Float) {
        val u = OGfx.unitsPerPoint
        var n = kotlin.math.abs(number)
        val digits = mutableListOf<Int>()
        do {
            digits.add((n % 10).toInt())
            n /= 10
        } while (n > 0)
        val shift = this.pitch * (digits.size - 1) * (1f - this.alignRate)
        digits.forEachIndexed { k, digit ->
            OGfx.draw(batch, this.tile, digit, x + (shift - k * this.pitch) * u, y)
        }
    }
}
