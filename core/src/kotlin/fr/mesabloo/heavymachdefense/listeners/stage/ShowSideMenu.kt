package fr.mesabloo.heavymachdefense.listeners.stage

import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import fr.mesabloo.heavymachdefense.managers.assets.StageAssetsManager
import fr.mesabloo.heavymachdefense.orig.OSound
import ktx.actors.alpha
import kotlin.reflect.KMutableProperty0

/**
 * Switches the slot bar on the right to one of the three control modes of the original (units, special
 * attacks, formation), with the original's sound for each (UIType_BuildMach, UIType_SpAttack, UIType_Formation).
 */
class ShowSideMenu(
    private val titleKind: KMutableProperty0<StageAssetsManager.UI.TitleKind>,
    private val kind: StageAssetsManager.UI.TitleKind,
    private val shown: Group,
    private vararg val hidden: Group,
) : ClickListener() {
    override fun touchDown(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) =
        !event.isCancelled

    override fun touchUp(event: InputEvent, x: Float, y: Float, pointer: Int, button: Int) {
        if (this.titleKind.get() != this.kind) {
            OSound.play(
                when (this.kind) {
                    StageAssetsManager.UI.TitleKind.BUILD_MACH -> 18
                    StageAssetsManager.UI.TitleKind.SPECIAL_ATTACK -> 19
                    StageAssetsManager.UI.TitleKind.FORMATION -> 20
                }
            )
        }
        this.titleKind.set(this.kind)

        this.shown.alpha = 1f
        this.shown.touchable = Touchable.enabled
        for (group in this.hidden) {
            group.alpha = 0f
            group.touchable = Touchable.disabled
        }
    }
}
