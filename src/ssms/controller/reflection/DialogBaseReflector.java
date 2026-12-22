package ssms.controller.reflection;

import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class DialogBaseReflector extends UIPanelReflector {

    public DialogBaseReflector(UIPanelAPI dialog) {
        super(dialog);
    }

    public static Class<?> getDialogBaseCls() {
        return StarsectorBridges.get().dialogBaseCls;
    }

    public boolean isBeingDismissed() {
        return StarsectorBridges.get().dialog.isBeingDismissed(panel);
    }

    public boolean getAbsorbOutsideEvents() {
        return StarsectorBridges.get().dialog.getAbsorbOutsideEvents(panel);
    }
}
