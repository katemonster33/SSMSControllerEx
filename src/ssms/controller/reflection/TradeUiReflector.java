package ssms.controller.reflection;

import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class TradeUiReflector extends UIPanelReflector {
    CoreUIAPI coreUIAPI;

    private TradeUiReflector(UIPanelAPI tradeObj, CoreUIAPI coreUIAPI) {
        super(tradeObj);
        this.coreUIAPI = coreUIAPI;
    }

    public CoreUIAPI getCoreUIAPI() {
        return coreUIAPI;
    }

    public static TradeUiReflector TryGet(CoreUIAPI coreUIAPI, UIPanelReflector parentPanel) {
        var bridges = StarsectorBridges.get();
        if (parentPanel != null && bridges.tradeParentCls.isAssignableFrom(parentPanel.getPanel().getClass())) {
            var childItems = parentPanel.getChildItems();
            if (childItems != null && !childItems.isEmpty() && bridges.tradePanelCls.isAssignableFrom(childItems.get(0).getClass())) {
                return new TradeUiReflector((UIPanelAPI) childItems.get(0), coreUIAPI);
            }
        }
        return null;
    }

    public CargoDataGridViewReflector getOtherCargoView() {
        var bridge = StarsectorBridges.get().tradeUi;
        var cargoViewParent = bridge.getEntityCargoDisplay(panel);
        return new CargoDataGridViewReflector(bridge.getCargoDataView(cargoViewParent), cargoViewParent);
    }

    public CargoDataGridViewReflector getPlayerCargoView() {
        var bridge = StarsectorBridges.get().tradeUi;
        var cargoViewParent = bridge.getPlayerCargoDisplay(panel);
        return new CargoDataGridViewReflector(bridge.getCargoDataView(cargoViewParent), cargoViewParent);
    }

    public CargoTransferHandlerReflector getCargoTransferHandler() {
        return new CargoTransferHandlerReflector(StarsectorBridges.get().tradeUi.getTransferHandler(panel));
    }
}
