package ssms.controller.reflection;

import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class CoreUIHUD extends UIPanelReflector {

    public CoreUIHUD(UIPanelAPI uiPanelAPI) {
        super(uiPanelAPI);
    }

    public static CoreUIHUD tryGet(UIPanelAPI pnl) {
        if (pnl != null && StarsectorBridges.get().coreUiHudCls.isAssignableFrom(pnl.getClass())) {
            return new CoreUIHUD(pnl);
        }
        return null;
    }
}
