package ssms.controller.reflection;

import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.List;

public class DeploymentUiReflector {
    UIPanelAPI deploymentUiObj;

    public DeploymentUiReflector(UIPanelAPI deploymentUiObject) {
        this.deploymentUiObj = deploymentUiObject;
    }

    public List<ButtonAPI> getAllButtons() {
        var innerPanel = new UIPanelReflector(StarsectorBridges.get().dialog.getInnerPanel(deploymentUiObj));
        return innerPanel.getChildButtons(true);
    }

    public Object getDialogObject() {
        return deploymentUiObj;
    }
}
