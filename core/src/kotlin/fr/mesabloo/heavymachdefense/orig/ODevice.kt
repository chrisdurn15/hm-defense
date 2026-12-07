package fr.mesabloo.heavymachdefense.orig

/**
 * The device the original game believes it runs on (-[EAGLView initWithCoder:]): 1 iPad, 2 iPhone,
 * 3 iPhone with a retina screen (content scale 2). The remake plays as a retina iPhone.
 *
 * -[GobWorld init] then sets the world's sizes from it: on iPad the world is drawn at full size
 * (deviceScale 1, map 2048 tall); on iPhone everything in the world is halved (deviceScale 0.5, map 1024 tall),
 * and a retina iPhone draws those points at 2 pixels each.
 */
object ODevice {
    const val IPAD = 1
    const val IPHONE = 2
    const val IPHONE_RETINA = 3

    /** Must be set before [origData] is first read: the loaders scale the data for the device. */
    var type = IPHONE_RETINA

    val isPad: Boolean get() = this.type == IPAD

    /** -[GobWorld deviceScale] */
    val scale: Float get() = if (this.isPad) 1f else 0.5f

    /** Pixels per point: 2 on a retina screen (setContentScaleFactor: 2). */
    val contentScale: Float get() = if (this.type == IPHONE_RETINA) 2f else 1f
}
