package fr.mesabloo.heavymachdefense.ios;

import com.badlogic.gdx.backends.iosrobovm.IOSApplication;
import com.badlogic.gdx.backends.iosrobovm.IOSApplicationConfiguration;
import fr.mesabloo.heavymachdefense.MainGame;
import fr.mesabloo.heavymachdefense.ui.GDXDialogKt;
import org.robovm.apple.foundation.NSAutoreleasePool;
import org.robovm.apple.uikit.UIApplication;

/** Starts the game on iPhone, portrait, like the original. */
public class IOSLauncher extends IOSApplication.Delegate {
    @Override
    protected IOSApplication createApplication() {
        IOSApplicationConfiguration config = new IOSApplicationConfiguration();
        config.orientationPortrait = true;
        config.orientationLandscape = false;
        config.preventScreenDimming = true;
        GDXDialogKt.setDialogs(new IOSDialogs());
        return new IOSApplication(new MainGame(), config);
    }

    public static void main(String[] argv) {
        NSAutoreleasePool pool = new NSAutoreleasePool();
        UIApplication.main(argv, null, IOSLauncher.class);
        pool.close();
    }
}
