package ssms.controller.reflection;

import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class CoreUIReflector extends UIPanelReflector {
    CoreUIAPI coreUIAPI;

    public CoreUIReflector(CoreUIAPI coreUi) {
        super((UIPanelAPI) coreUi);
        coreUIAPI = coreUi;
    }

    public UIPanelAPI getAbilityBar() {
        return StarsectorBridges.get().coreUI.getAbilityBar(coreUIAPI);
    }

    public CoreUIAPI getCoreUIAPI() {
        return coreUIAPI;
    }

    public UIPanelAPI getLogistics() {
        return StarsectorBridges.get().coreUI.getLogistics(coreUIAPI);
    }

    public UIPanelAPI getCourse() {
        return StarsectorBridges.get().coreUI.getCourse(coreUIAPI);
    }

    public UIPanelAPI getCurrentTab() {
        return StarsectorBridges.get().coreUI.getCurrentTab(coreUIAPI);
    }
}
