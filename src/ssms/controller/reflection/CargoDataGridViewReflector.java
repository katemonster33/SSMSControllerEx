package ssms.controller.reflection;

import com.fs.starfarer.api.ui.PositionAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.campaign.ui.trade.CargoDataGridView;
import com.fs.starfarer.campaign.ui.trade.CargoStackView;
import com.fs.starfarer.campaign.util.CollectionView;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.ArrayList;
import java.util.List;

public class CargoDataGridViewReflector {
    CargoDataGridView cargoDataGridView;
    UIPanelAPI dataGridParent;

    public CargoDataGridViewReflector(CargoDataGridView cargoGridView, UIPanelAPI parent) {
        this.cargoDataGridView = cargoGridView;
        this.dataGridParent = parent;
    }

    public ScrollPanelAPI getScroller() {
        return StarsectorBridges.get().cargoDataGridView.getScroller(cargoDataGridView);
    }

    public PositionAPI getPosition() {
        return dataGridParent.getPosition();
    }

    public CargoDataGridView getPrivateObject() {
        return cargoDataGridView;
    }

    public List<CargoStackView> getStacks() {
        Object stackViewObj = StarsectorBridges.get().cargoDataGridView.getStackView(cargoDataGridView);
        if (stackViewObj instanceof CollectionView<?> stackView) {
            List<CargoStackView> output = new ArrayList<>();
            for (var child : stackView.getViews()) {
                if (child instanceof CargoStackView cargoStackView) {
                    output.add(cargoStackView);
                }
            }
            return output;
        }
        return null;
    }
}
