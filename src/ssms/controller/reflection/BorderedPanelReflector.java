package ssms.controller.reflection;

import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class BorderedPanelReflector extends UIPanelReflector {
    CoreUIAPI coreUIAPI;

    private BorderedPanelReflector(UIPanelAPI borderedPanel, CoreUIAPI coreUIAPI) {
        super(borderedPanel);
        this.coreUIAPI = coreUIAPI;
    }

    public CoreUIAPI getCoreUIAPI() {
        return coreUIAPI;
    }

    public UIPanelReflector getInnerPanel() {
        return new UIPanelReflector(StarsectorBridges.get().borderedPanel.getPanel(panel));
    }

    public static BorderedPanelReflector TryGet(CoreUIAPI coreUIAPI, UIPanelAPI panelObj) {
        if (panelObj != null && StarsectorBridges.get().borderedPanelCls.isAssignableFrom(panelObj.getClass())) {
            return new BorderedPanelReflector(panelObj, coreUIAPI);
        }
        return null;
    }
}
