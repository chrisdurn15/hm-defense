package fr.mesabloo.heavymachdefense.ios;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.iosrobovm.IOSApplication;
import fr.mesabloo.heavymachdefense.ui.PlatformDialogs;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import org.robovm.apple.uikit.UIAlertAction;
import org.robovm.apple.uikit.UIAlertActionStyle;
import org.robovm.apple.uikit.UIAlertController;
import org.robovm.apple.uikit.UIAlertControllerStyle;
import org.robovm.apple.uikit.UITextField;

/** The iPhone's system dialogs (UIAlertController) for the remake's save menu. */
public class IOSDialogs implements PlatformDialogs {
    private static void present(UIAlertController alert) {
        ((IOSApplication) Gdx.app).getUIViewController().presentViewController(alert, true, null);
    }

    @Override
    public void textPrompt(String title, String message, Function1<? super String, Unit> onConfirm) {
        UIAlertController alert = new UIAlertController(title, message, UIAlertControllerStyle.Alert);
        alert.addTextField(field -> {});
        alert.addAction(new UIAlertAction("Cancel", UIAlertActionStyle.Cancel, action -> {}));
        alert.addAction(new UIAlertAction("OK", UIAlertActionStyle.Default, action -> {
            UITextField field = alert.getTextFields().get(0);
            String text = field.getText() == null ? "" : field.getText();
            Gdx.app.postRunnable(() -> onConfirm.invoke(text));
        }));
        present(alert);
    }

    @Override
    public void message(String title, String message, String button) {
        UIAlertController alert = new UIAlertController(title, message, UIAlertControllerStyle.Alert);
        alert.addAction(new UIAlertAction(button, UIAlertActionStyle.Default, action -> {}));
        present(alert);
    }

    @Override
    public void confirm(String title, String message, String no, String yes, Function0<Unit> onYes) {
        UIAlertController alert = new UIAlertController(title, message, UIAlertControllerStyle.Alert);
        alert.addAction(new UIAlertAction(no, UIAlertActionStyle.Cancel, action -> {}));
        alert.addAction(new UIAlertAction(yes, UIAlertActionStyle.Destructive, action ->
            Gdx.app.postRunnable(onYes::invoke)));
        present(alert);
    }
}
