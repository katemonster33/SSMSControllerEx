package ssms.controller.reflection;

import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.List;

public class MessageBoxReflector extends DialogBaseReflector {

    public static boolean isMsgBox(UIPanelAPI obj) {
        return StarsectorBridges.get().messageBoxCls.isAssignableFrom(obj.getClass());
    }

    public MessageBoxReflector(UIPanelAPI dialogObject) {
        super(dialogObject);
    }

    public List<ButtonAPI> getDialogButtons() {
        return getInnerPanel().getChildButtons(true);
    }

    public UIPanelReflector getInnerPanel() {
        return new UIPanelReflector(StarsectorBridges.get().dialog.getInnerPanel(panel));
    }

    public Object getDialogObject() {
        return panel;
    }

    public void doActionPerformed(Object obj1, Object obj2) {
        StarsectorBridges.get().dialog.actionPerformed(panel, obj1, obj2);
    }
}
