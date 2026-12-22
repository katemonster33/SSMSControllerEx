package ssms.controller.reflection;

import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.ArrayList;
import java.util.List;

public class FleetTabReflector {
    CoreUIAPI coreUIAPI;
    UIPanelReflector fleetListObj, sidePanelObj, fleetGridPanelObj;

    private FleetTabReflector(CoreUIAPI parentCoreUi, UIPanelReflector fleetListObj, UIPanelReflector sidePanelObj, UIPanelReflector fleetGridPanelObj) {
        this.coreUIAPI = parentCoreUi;
        this.fleetListObj = fleetListObj;
        this.sidePanelObj = sidePanelObj;
        this.fleetGridPanelObj = fleetGridPanelObj;
    }

    public List<ButtonAPI> getButtons() {
        var buttons = new ArrayList<ButtonAPI>();
        buttons.addAll(sidePanelObj.getChildButtons(true));
        return buttons;
    }

    public float getItemHeight() {
        return StarsectorBridges.get().uiTable.getItemHeight(fleetGridPanelObj.getPanel());
    }

    public float getItemWidth() {
        return StarsectorBridges.get().uiTable.getItemWidth(fleetGridPanelObj.getPanel());
    }

    public List<?> getItems() {
        return StarsectorBridges.get().uiTable.getItems(fleetGridPanelObj.getPanel());
    }

    public int getColumns() {
        return StarsectorBridges.get().uiTable.getColumns(fleetGridPanelObj.getPanel());
    }

    public static FleetTabReflector TryGet(CoreUIAPI coreUIAPI, UIPanelReflector parentPanel) {
        var children = parentPanel.getChildPanels();
        if (children.size() == 2) {
            UIPanelReflector fleetListObj = new UIPanelReflector(children.get(0));
            UIPanelReflector sidePanelObj = new UIPanelReflector(children.get(1));
            var fleetLstChildren = fleetListObj.getChildItems();
            if (fleetLstChildren.size() == 2 && fleetLstChildren.get(1) instanceof UIPanelAPI fleetGridPanel
                    && StarsectorBridges.get().uiTableListCls.isAssignableFrom(fleetGridPanel.getClass())) {
                return new FleetTabReflector(coreUIAPI, fleetListObj, sidePanelObj, new UIPanelReflector(fleetGridPanel));
            }
        }
        return null;
    }
}
