package ssms.controller.reflection;

import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.campaign.ui.UITable;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.ArrayList;
import java.util.List;

public class UITableReflector {
    UITable uiTable;
    UIPanelAPI uiTableList;

    public UITableReflector(UITable uiTable) {
        this.uiTable = uiTable;
        this.uiTableList = StarsectorBridges.get().uiTable.getList(uiTable);
    }

    public void ensureVisible(UIComponentAPI componentAPI) {
        StarsectorBridges.get().uiTable.ensureVisible(uiTableList, componentAPI);
    }

    public List<UIComponentAPI> getItems() {
        List<?> items = StarsectorBridges.get().uiTable.getItems(uiTableList);
        List<UIComponentAPI> components = new ArrayList<>();
        for (var item : items) {
            if (item instanceof UIComponentAPI uiComponentAPI) {
                components.add(uiComponentAPI);
            }
        }
        return components;
    }
}
