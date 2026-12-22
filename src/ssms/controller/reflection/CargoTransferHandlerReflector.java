package ssms.controller.reflection;

import com.fs.starfarer.api.campaign.CargoTransferHandlerAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.campaign.ui.trade.CargoItemStack;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class CargoTransferHandlerReflector {
    CargoTransferHandlerAPI cargoTransferHandler;

    public CargoTransferHandlerReflector(CargoTransferHandlerAPI cargoTransferHandler) {
        this.cargoTransferHandler = cargoTransferHandler;
    }

    public CargoItemStack getPickedUpStack() {
        return StarsectorBridges.get().cargoTransferHandler.getPickedUpStack(cargoTransferHandler);
    }

    public UIPanelAPI getOrigStackSource() {
        return StarsectorBridges.get().cargoTransferHandler.getOrigStackSource(cargoTransferHandler);
    }

    public CargoTransferHandlerAPI getCargoTransferHandler() {
        return cargoTransferHandler;
    }

    public UIPanelAPI getScrollbar() {
        return StarsectorBridges.get().cargoTransferHandler.getScrollbar(cargoTransferHandler);
    }
}
