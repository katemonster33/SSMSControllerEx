package ssms.controller.reflection;

import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public final class ButtonReflector extends UIComponentReflector {
    ButtonAPI button;

    public static void init(Class<? extends ButtonAPI> buttonType) {
        // Eagerly compiled by StarsectorBridges; kept for API compatibility
        StarsectorBridges.get();
    }

    public ButtonReflector(ButtonAPI buttonAPI) {
        super(buttonAPI);
        this.button = buttonAPI;
    }

    public UIPanelAPI getRendererPanel() {
        var bridge = StarsectorBridges.get().button;
        Object btnPanel = bridge.getRendererPanelRaw(button);
        if (btnPanel != null) {
            return bridge.getRendererInnerPanel(btnPanel);
        }
        return null;
    }

    public ButtonAPI getButton() {
        return button;
    }

    public boolean isCheckbox() {
        return StarsectorBridges.get().button.getRendererCheckbox(button) != null;
    }

    public static Class<?> getButtonType() {
        return StarsectorBridges.get().buttonCls;
    }
}
