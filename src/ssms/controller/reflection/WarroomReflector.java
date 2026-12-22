package ssms.controller.reflection;

import com.fs.starfarer.api.ui.UIPanelAPI;

public class WarroomReflector extends UIPanelReflector {
    UIPanelReflector buttonGroupPanel;

    public WarroomReflector(UIPanelAPI warroomObj) {
        super(warroomObj);
        this.buttonGroupPanel = new UIPanelReflector(getChildPanels().get(0));
    }
}
