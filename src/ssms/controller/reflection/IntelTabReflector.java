package ssms.controller.reflection;

import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.campaign.comms.v2.EventsPanel;
import com.fs.starfarer.campaign.ui.intel.FactionIntelPanel;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class IntelTabReflector extends UIPanelReflector {
    CoreUIAPI coreUIAPI;
    BorderedPanelReflector borderedPanelReflector;
    UIPanelAPI intelUiParent;

    private IntelTabReflector(CoreUIAPI coreUIAPI, BorderedPanelReflector borderedPanelReflector, UIPanelAPI intelUiParent) {
        super(intelUiParent);
        this.coreUIAPI = coreUIAPI;
        this.borderedPanelReflector = borderedPanelReflector;
        this.intelUiParent = intelUiParent;
    }

    public EventsPanel getEventsPanel() {
        return StarsectorBridges.get().intelTab.getEventsPanel(intelUiParent);
    }

    public FactionIntelPanel getFactionIntelPanel() {
        return StarsectorBridges.get().intelTab.getFactionPanel(intelUiParent);
    }

    public UIPanelReflector getPlanetTabData() {
        return new UIPanelReflector(StarsectorBridges.get().intelTab.getPlanetsPanel(intelUiParent));
    }

    public BorderedPanelReflector getBorderedPanel() {
        return borderedPanelReflector;
    }

    public static IntelTabReflector TryGet(CoreUIAPI coreUIAPI, UIPanelReflector intelPanelReflector) {
        UIPanelAPI intelTabUi = intelPanelReflector.getPanel();
        if (intelTabUi != null && StarsectorBridges.get().intelTabCls.isAssignableFrom(intelTabUi.getClass())) {
            var borderedPanel = BorderedPanelReflector.TryGet(coreUIAPI, intelPanelReflector.getParent());
            return new IntelTabReflector(coreUIAPI, borderedPanel, intelTabUi);
        }
        return null;
    }
}
