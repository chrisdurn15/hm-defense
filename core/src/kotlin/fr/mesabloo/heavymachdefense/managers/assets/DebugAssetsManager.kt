package fr.mesabloo.heavymachdefense.managers.assets

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.utils.Disposable


class DebugAssetsManager : Disposable {
    companion object {
        /**
         * Key for the background of the debug overlay.
         *
         * The image file this used to point to (`gfx/ui/debug/black.9.png`) was never committed,
         * so the texture is now generated in code instead of being loaded from disk.
         */
        const val BLACK_BG = "gfx/ui/debug/black.9.png"

        const val FONT: String = "cone_14"

        // Must be larger than the 7px nine-patch borders used in `ui/debug/Information.kt`.
        private const val BLACK_BG_SIZE = 16
    }

    lateinit var font: BitmapFont
        private set

    private var blackBackground: Texture? = null

    fun preload() {
        this.blackBackground = Pixmap(BLACK_BG_SIZE, BLACK_BG_SIZE, Pixmap.Format.RGBA8888).let { pixmap ->
            pixmap.setColor(0f, 0f, 0f, 0.7f)
            pixmap.fill()
            Texture(pixmap).also { pixmap.dispose() }
        }

        this.font = BitmapFont(Gdx.files.internal("fonts/$FONT.fnt")).also {
            it.setUseIntegerPositions(false)
        }
    }

    // Everything is created synchronously in `preload`, so there is nothing left to wait for.
    fun isFullyLoaded() = true

    fun get(path: String): Texture =
        if (path == BLACK_BG) {
            this.blackBackground ?: throw IllegalStateException("DebugAssetsManager.preload() was not called")
        } else {
            assetManager.get(path)
        }

    override fun dispose() {
        this.blackBackground?.dispose()
        this.blackBackground = null
    }
}

val debugAssetsManager by lazy { DebugAssetsManager() }
