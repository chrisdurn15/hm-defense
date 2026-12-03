package fr.mesabloo.heavymachdefense.world

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Disposable
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The original game's projectile and explosion sprites (`gfx/projectiles`, decoded from the app).
 */
object ProjectileSprites : Disposable {
    private const val FOLDER = "gfx/projectiles"

    /** The bullet sheet is a grid of 32 x 16 cells, 4 per row: `Bullet_NN` is cell NN. */
    private const val BULLET_SHEET = "Blt_Bullet"
    private const val BULLET_WIDTH = 32
    private const val BULLET_HEIGHT = 16
    private const val BULLETS_PER_ROW = 4

    /** Columns and rows of each animation sheet, as the original registers them. */
    private val GRIDS = mapOf(
        "Efx_Damage" to Pair(6, 1),
        "Efx_DamageHMG" to Pair(8, 1),
        "Efx_ExplodeGround" to Pair(4, 5),
        "Efx_Explode02" to Pair(6, 4),
        "Efx_ExplodePlasma" to Pair(4, 4),
        "Efx_ExplodeIon" to Pair(4, 4),
        "Efx_Nuclear" to Pair(1, 1),
    )

    private val textures = mutableMapOf<String, Texture?>()
    private val animations = mutableMapOf<String, List<TextureRegion>?>()

    fun texture(name: String): Texture? = this.textures.getOrPut(name) {
        val file = Gdx.files.internal("$FOLDER/$name.png")
        if (file.exists()) Texture(file) else null
    }

    /** The sprite of a bullet tile name such as `Bullet_06`, or `null` for anything else. */
    fun bullet(tile: String?): TextureRegion? {
        val index = tile?.removePrefix("Bullet_")?.toIntOrNull() ?: return null
        val sheet = this.texture(BULLET_SHEET) ?: return null
        return TextureRegion(
            sheet,
            (index % BULLETS_PER_ROW) * BULLET_WIDTH,
            (index / BULLETS_PER_ROW) * BULLET_HEIGHT,
            BULLET_WIDTH,
            BULLET_HEIGHT
        )
    }

    /**
     * The frames of an explosion such as `ExplodeGround` (sheet `Efx_ExplodeGround.png`), or `null` if unknown.
     * Some sheets do not divide into whole pixels, so frames are cut with texture coordinates, like the original.
     */
    fun animation(effect: String?): List<TextureRegion>? {
        if (effect == null) return null
        val name = "Efx_$effect"
        return this.animations.getOrPut(name) {
            val (columns, rows) = GRIDS[name] ?: return@getOrPut null
            val sheet = this.texture(name) ?: return@getOrPut null
            (0 until rows).flatMap { row ->
                (0 until columns).map { column ->
                    TextureRegion(sheet).also {
                        it.setRegion(
                            column.toFloat() / columns,
                            row.toFloat() / rows,
                            (column + 1f) / columns,
                            (row + 1f) / rows
                        )
                    }
                }
            }
        }
    }

    override fun dispose() {
        this.textures.values.forEach { it?.dispose() }
        this.textures.clear()
        this.animations.clear()
    }
}

/**
 * Plays an animation once, centered on a point, then removes itself.
 */
class EffectAnimation(private val frames: List<TextureRegion>, x: Float, y: Float, scale: Float) :
    Image(frames.first()) {
    private companion object {
        /** PLACEHOLDER: the original's animation speed is not decoded yet. */
        const val FRAMES_PER_SECOND = 30f
    }

    private var time = 0f

    init {
        this.touchable = Touchable.disabled
        this.setSize(frames.first().regionWidth.toFloat(), frames.first().regionHeight.toFloat())
        this.setOrigin(this.width / 2f, this.height / 2f)
        this.setScale(scale)
        this.setPosition(x - this.width / 2f, y - this.height / 2f)
        this.rotation = MathUtils.random(360f)
    }

    override fun act(delta: Float) {
        super.act(delta)

        this.time += delta
        val frame = (this.time * FRAMES_PER_SECOND).toInt()
        if (frame >= this.frames.size) {
            this.remove()
        } else {
            (this.drawable as TextureRegionDrawable).region = this.frames[frame]
        }
    }
}

/**
 * A sprite stretched between two points that fades out: rail gun, shotgun and ion shots, lasers.
 */
class Beam(region: TextureRegion, fromX: Float, fromY: Float, toX: Float, toY: Float, thickness: Float) :
    Image(region) {
    private companion object {
        /** PLACEHOLDER: how long a beam stays visible, in seconds. */
        const val LIFETIME = 0.15f
    }

    private var time = 0f

    init {
        this.touchable = Touchable.disabled
        this.setSize(hypot(toX - fromX, toY - fromY), thickness)
        this.setOrigin(0f, thickness / 2f)
        this.setPosition(fromX, fromY - thickness / 2f)
        this.rotation = atan2(toY - fromY, toX - fromX) * MathUtils.radiansToDegrees
    }

    override fun act(delta: Float) {
        super.act(delta)

        this.time += delta
        if (this.time >= LIFETIME) this.remove()
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        super.draw(batch, parentAlpha * (1f - this.time / LIFETIME).coerceIn(0f, 1f))
    }
}

/**
 * A puff of missile smoke that fades out where it was left.
 */
class TrailPuff(region: TextureRegion, x: Float, y: Float, angle: Float) : Image(region) {
    private companion object {
        const val LIFETIME = 0.3f
    }

    private var time = 0f

    init {
        this.touchable = Touchable.disabled
        this.setOrigin(this.width / 2f, this.height / 2f)
        this.setPosition(x - this.width / 2f, y - this.height / 2f)
        this.rotation = angle
    }

    override fun act(delta: Float) {
        super.act(delta)

        this.time += delta
        if (this.time >= LIFETIME) this.remove()
    }

    override fun draw(batch: Batch, parentAlpha: Float) {
        super.draw(batch, parentAlpha * (1f - this.time / LIFETIME).coerceIn(0f, 1f))
    }
}
