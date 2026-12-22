package ssms.controller.reflection;

import com.fs.graphics.util.Fader;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class UIComponentReflector {
    UIComponentAPI uiComponentAPI;

    public UIComponentReflector(UIComponentAPI uiComponentAPI) {
        this.uiComponentAPI = uiComponentAPI;
    }

    public static Class<?> getUIComponentClass() {
        return StarsectorBridges.get().uiComponentCls;
    }

    public Fader getFader() {
        return StarsectorBridges.get().uiPanel.getFader(uiComponentAPI);
    }

    public UIPanelAPI getParent() {
        return StarsectorBridges.get().uiPanel.getParent(uiComponentAPI);
    }

    public static boolean isComponent(Class<?> cls) {
        return StarsectorBridges.get().uiComponentCls.isAssignableFrom(cls);
    }
}
