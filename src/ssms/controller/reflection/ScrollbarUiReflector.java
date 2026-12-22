package ssms.controller.reflection;

import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class ScrollbarUiReflector extends UIPanelReflector {

    public ScrollbarUiReflector(UIPanelAPI scrollbarObj) {
        super(scrollbarObj);
    }

    public UIPanelAPI getPrivateObj() {
        return panel;
    }

    public int getValue() {
        return StarsectorBridges.get().cargoTransferHandler.getScrollbarValue(panel);
    }
}
