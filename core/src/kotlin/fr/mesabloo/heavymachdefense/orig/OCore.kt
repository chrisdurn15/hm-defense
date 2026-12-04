package fr.mesabloo.heavymachdefense.orig

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Small helpers shared by the port of the original's battle code.
 */

/** The original advances its game clock by this much every frame (-[GobWorld tick]); it runs at 60 frames a second. */
const val TICK = 0.0166f

const val PI = 3.14159265f
const val TWO_PI = 6.2831853f

/** The original's random(): a number from 0 to 2^31 - 1. */
object ORandom {
    private val random = java.util.Random()

    fun next(): Int = this.random.nextInt(Int.MAX_VALUE)

    /** random() * 4.65661e-10, the original's way of getting a number from 0 to 1. */
    fun next01(): Float = this.next() * 4.65661e-10f
}

class Vec(var x: Float = 0f, var y: Float = 0f) {
    fun set(x: Float, y: Float): Vec { this.x = x; this.y = y; return this }
    fun set(o: Vec): Vec = this.set(o.x, o.y)
    fun copy() = Vec(this.x, this.y)
    fun lengthSq() = this.x * this.x + this.y * this.y
    fun length() = sqrt(this.lengthSq())
    override fun toString() = "($x, $y)"
}

/** +[QVector vector:Dot:] */
fun dot(ax: Float, ay: Float, bx: Float, by: Float) = ax * bx + ay * by

/** +[QVector vector:Cross:] */
fun cross(ax: Float, ay: Float, bx: Float, by: Float) = ax * by - ay * bx

fun atan2f(y: Float, x: Float) = atan2(y.toDouble(), x.toDouble()).toFloat()
fun sinf(a: Float) = sin(a.toDouble()).toFloat()
fun cosf(a: Float) = cos(a.toDouble()).toFloat()
fun absf(a: Float) = abs(a)

/**
 * The original's way of turning an angle stored in [current] toward [target]: it moves the stored angle by
 * 2 pi when the difference is more than pi, and returns the (possibly moved) current angle.
 */
fun wrapToward(current: Float, target: Float): Float {
    val diff = target - current
    return when {
        diff > PI -> current + TWO_PI
        diff < -PI -> current - TWO_PI
        else -> current
    }
}

/** +[QVector easyOut:To:Div:Min:] on one value. */
fun easyOut(value: Float, to: Float, div: Float, min: Float): Float {
    if (value == to) return value
    return if (abs(to - value) > min) value + (to - value) / div else to
}
