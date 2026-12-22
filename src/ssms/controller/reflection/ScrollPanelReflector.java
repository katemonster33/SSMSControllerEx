package ssms.controller.reflection;

import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class ScrollPanelReflector extends UIPanelReflector {
    ScrollPanelAPI scrollPanelAPI;

    public ScrollPanelReflector(ScrollPanelAPI scrollPanelAPI) {
        super((UIPanelAPI) scrollPanelAPI);
        this.scrollPanelAPI = scrollPanelAPI;
    }

    public ScrollPanelAPI getScrollPanel() {
        return scrollPanelAPI;
    }

    public void clampOffset() {
        StarsectorBridges.get().scrollPanel.clampOffset(scrollPanelAPI);
    }

    public UIPanelAPI getContentContainer() {
        return StarsectorBridges.get().scrollPanel.getContentContainer(scrollPanelAPI);
    }

    public void ensureVisible(UIComponentAPI component) {
        StarsectorBridges.get().scrollPanel.ensureVisible(scrollPanelAPI, component);
    }

    public void scrollToY(float yVal) {
        float var2 = getPanel().getPosition().getHeight();
        float var3 = getContentContainer().getPosition().getHeight();
        if (yVal < 0.0F || var2 > var3) {
            yVal = 0.0F;
        } else if ((yVal + var2) > var3) {
            yVal = var3 - var2;
        }
        getScrollPanel().setYOffset(yVal);
    }

    public void scrollToX(float xVal) {
        float var2 = getPanel().getPosition().getWidth();
        float var3 = getContentContainer().getPosition().getWidth();
        if (xVal < 0.0F || var2 > var3) {
            xVal = 0.0F;
        } else if ((xVal + var2) > var3) {
            xVal = var3 - var2;
        }
        getScrollPanel().setXOffset(xVal);
    }
}
