package ssms.controller.reflection;

import com.fs.graphics.util.Fader;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class CoursePanelReflector extends UIPanelReflector {
    public CoursePanelReflector(UIPanelAPI uiPanelAPI) {
        super(uiPanelAPI);
    }

    public Fader getInner() {
        return StarsectorBridges.get().coursePanel.getInner(panel);
    }
}
