package fr.mesabloo.heavymachdefense.desktop

import com.badlogic.gdx.Files
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import fr.mesabloo.heavymachdefense.MainGame
import fr.mesabloo.heavymachdefense.ui.dialogs

fun main() {
    dialogs = DesktopDialogs()

    val config = Lwjgl3ApplicationConfiguration()
    config.setIdleFPS(30)
    config.setForegroundFPS(60)
    config.setWindowedMode(640, 960) // a retina iPhone screen (320 x 480 points), like the original on iPhone
    config.setTitle("Heavy MACH: Defense")
    config.setWindowIcon(Files.FileType.Internal, "gfx/nIcon57.png")

    Lwjgl3Application(MainGame(), config)
}