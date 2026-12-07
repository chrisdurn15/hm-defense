package fr.mesabloo.heavymachdefense.orig

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.audio.Sound
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.utils.Disposable

/**
 * An image of the original split in a grid of tiles, like the original's QTile (`tileSplitX:splitY:`).
 * [originX]/[originY] move the rotation pivot, like `setOriginX:`/`setOriginY:` (only used when rotated,
 * as in -[QobImage tick]).
 */
class OTile(val name: String, val texture: Texture, val splitX: Int, val splitY: Int) {
    /**
     * Whether the original flags this image for retina (Texture2D forRetina): on iPhone such an image is drawn
     * at half size, one image pixel per screen pixel (-[QobImage tick] scales it by 0.5). The original sets the
     * flag through -[ResMgr_Tile getTileForRetina:] (never on iPad); images are cached by name, so the flag of
     * the first load stays unless a later getTileForRetina: sets it.
     */
    val retina: Boolean = !ODevice.isPad && this.name !in OGfx.NON_RETINA
    var originX = 0f
    var originY = 0f
    val tileCnt: Int get() = this.splitX * this.splitY
    val tileWidth: Float get() = this.texture.width.toFloat() / this.splitX
    val tileHeight: Float get() = this.texture.height.toFloat() / this.splitY

    private val regions = Array(this.tileCnt) { index ->
        TextureRegion(this.texture).also {
            val column = index % this.splitX
            val row = index / this.splitX
            it.setRegion(
                column.toFloat() / this.splitX, row.toFloat() / this.splitY,
                (column + 1f) / this.splitX, (row + 1f) / this.splitY
            )
        }
    }

    fun region(tileNo: Int): TextureRegion = this.regions[tileNo.coerceIn(0, this.tileCnt - 1)]
}

/** Blend modes of the original's atlases: 0 normal, 2 additive (glows, trails). */
object OBlend {
    const val NORMAL = 0
    const val ADD = 2
}

object OGfx : Disposable {
    private const val FOLDER = "gfx/orig"

    /**
     * The world images the original loads with plain -[ResMgr_Tile getTile:] and never flags for retina
     * (-[GobWorld init] for the first two; Efx_Dash is not in the .ipa). On iPhone they are drawn at one image
     * pixel per point, and the game scales them by deviceScale itself where it needs to (the tracer and the
     * laser's lightning set scaleY to deviceScale). Every other world image is flagged: the weapon tables load
     * their effect and explosion images with getTileForRetina:, the parts are flagged by
     * -[GobMachParts setPartsInfo:], and -[GobWorld init] flags Blt_Bullet and Blt_Railgun, the only bullet
     * images the weapons use.
     */
    val NON_RETINA = setOf("Efx_BulletTrail", "Efx_Lightning", "Efx_Dash")

    /**
     * Screen units per point of the original. The remake's screen is measured in pixels of a retina iPhone
     * (640 x 960 for the original's 320 x 480 points), or in iPad pixels (768 x 1024) on iPad.
     */
    val unitsPerPoint: Float get() = if (ODevice.isPad) 1f else 2f

    /** Screen units per image pixel of [tile]: retina images are drawn at half a point per pixel. */
    fun unitsPerTexel(tile: OTile): Float = this.unitsPerPoint * (if (tile.retina) 0.5f else 1f)
    private val textures = mutableMapOf<String, Texture?>()
    private val tiles = mutableMapOf<String, OTile?>()

    /** Grids and origins the original registers when the world starts (-[GobWorld init]). */
    private val KNOWN = mapOf(
        "Efx_BulletTrail" to Triple(1, 1, null),
        "Efx_Lightning" to Triple(2, 4, null),
        "Efx_Explode01" to Triple(4, 2, null),
        "Efx_Explode02" to Triple(6, 4, floatArrayOf(0f, -44f)),
        "Efx_Explode03" to Triple(4, 4, null),
        "Efx_Explode04" to Triple(4, 4, null),
        "Efx_ExplodeIon" to Triple(4, 4, null),
        "Efx_ExplodePlasma" to Triple(4, 4, null),
        "Efx_ExplodeGround" to Triple(4, 5, null),
        "Efx_ExplodeBoss" to Triple(4, 4, null),
        "Efx_ExplodeNPC" to Triple(4, 4, null),
        "Efx_Fire" to Triple(4, 4, null),
        "Efx_Damage" to Triple(6, 1, null),
        "Efx_DamageHMG" to Triple(8, 1, floatArrayOf(-24f, 0f)),
        "Efx_Plasma" to Triple(8, 1, null),
        "Efx_Smoke" to Triple(4, 4, null),
        "Efx_RailgunEx" to Triple(4, 4, null),
        "Efx_Nuclear" to Triple(1, 1, null),
        "Efx_EMP" to Triple(1, 1, null),
        "Blt_Bullet" to Triple(4, 8, null),
        "Blt_Railgun" to Triple(1, 1, null),
        "BulletShell" to Triple(2, 1, null),
        "Target" to Triple(2, 1, null),
    )

    fun texture(name: String): Texture? = this.textures.getOrPut(name) {
        val file = Gdx.files.internal("$FOLDER/$name.png").takeIf { it.exists() } ?: Gdx.files.internal("$FOLDER/$name.jpg")
        if (file.exists()) Texture(file).also { it.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear) } else null
    }

    /** The tile sheet [name] (without `.png`), split as the original registers it, or [splitX] x [splitY]. */
    fun tile(name: String, splitX: Int = 1, splitY: Int = 1): OTile? = this.tiles.getOrPut(name) {
        val texture = this.texture(name) ?: return@getOrPut null
        val known = KNOWN[name]
        OTile(name, texture, known?.first ?: splitX, known?.second ?: splitY).also { tile ->
            known?.third?.let { tile.originX = it[0]; tile.originY = it[1] }
        }
    }

    /**
     * Draws one tile like -[QobImage tick]: centred on ([x], [y]), turned by [rotate] radians, flipped by
     * [reverse] (bit 1: horizontally, bit 2: vertically). [x] and [y] are in screen units; the image is sized
     * by [unitsPerTexel] times the scales, like the original sizes it in points.
     */
    fun draw(
        batch: Batch, tile: OTile, tileNo: Int, x: Float, y: Float,
        rotate: Float = 0f, scaleX: Float = 1f, scaleY: Float = 1f,
        alpha: Float = 1f, blend: Int = OBlend.NORMAL, reverse: Int = 0,
        r: Float = 1f, g: Float = 1f, b: Float = 1f,
    ) {
        if (alpha <= 0f) return
        val region = tile.region(tileNo)
        val k = this.unitsPerTexel(tile)
        val w = tile.tileWidth * k
        val h = tile.tileHeight * k
        var sx = scaleX
        var sy = scaleY
        if (reverse and 1 != 0) sx = -sx
        if (reverse and 2 != 0) sy = -sy
        this.setBlend(batch, blend)
        batch.setColor(r, g, b, alpha)
        // the pivot is the image centre moved by the tile's origin (only applied when the image is turned)
        val ox = if (rotate != 0f) tile.originX * k else 0f
        val oy = if (rotate != 0f) tile.originY * k else 0f
        batch.draw(
            region,
            x - w / 2f + ox, y - h / 2f + oy,
            w / 2f - ox, h / 2f - oy,
            w, h,
            sx, sy,
            rotate * MathUtils.radiansToDegrees
        )
        batch.setColor(1f, 1f, 1f, 1f)
    }

    private var currentBlend = -1

    fun setBlend(batch: Batch, blend: Int) {
        if (blend == this.currentBlend) return
        this.currentBlend = blend
        if (blend == OBlend.ADD) batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        else batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
    }

    fun resetBlend(batch: Batch) {
        this.currentBlend = -1
        this.setBlend(batch, OBlend.NORMAL)
    }

    override fun dispose() {
        this.textures.values.forEach { it?.dispose() }
        this.textures.clear()
        this.tiles.clear()
    }
}

/**
 * The original's sound effects: the numbered list of -[GlobalInfo loadSFX] (`sfxID:`), and weapon sounds by
 * file name. Sounds are in `sfx/orig`.
 */
object OSound : Disposable {
    val SFX = listOf(
        "UI_Click", "UI_Btn_OK", "UI_Btn_Cancel", "Game_GetItem", "Game_LowHP", "SFX_AirStrike",
        "SFX_OnMessage", "SFX_QuickSlot", "SFX_HitBody01", "SFX_HitBody02", "SFX_HitBody03", "SFX_HitBody04",
        "SFX_GroundHit", "SFX_ExplGround", "SFX_ExplMach", "DmgPlasma", "BuildMach", "BuildMachComplete",
        "UIType_BuildMach", "UIType_SpAttack", "UIType_Formation", "Install", "Uninstall", "BuySpAttack",
        "UpgradeBase", "UpgradeMach", "UpgradeSpAttack",
    )

    /** Volume of every effect (the original's SFX volume option). */
    var volume = 1f

    private val sounds = mutableMapOf<String, Sound?>()

    private fun sound(file: String): Sound? = this.sounds.getOrPut(file) {
        val handle = Gdx.files.internal("sfx/orig/$file")
        if (!handle.exists()) return@getOrPut null
        // a sound the backend cannot decode (libGDX only reads 16-bit WAV) is skipped, not fatal
        try {
            Gdx.audio.newSound(handle)
        } catch (e: Exception) {
            Gdx.app.error("OSound", "Cannot load sfx/orig/$file", e)
            null
        }
    }

    fun play(id: Int, gain: Float = 1f) {
        SFX.getOrNull(id)?.let { this.playFile("$it.wav", gain) }
    }

    fun playFile(file: String, gain: Float = 1f) {
        if (gain <= 0f) return
        this.sound(file)?.play(this.volume * gain.coerceIn(0f, 1f))
    }

    override fun dispose() {
        this.sounds.values.forEach { it?.dispose() }
        this.sounds.clear()
    }
}
