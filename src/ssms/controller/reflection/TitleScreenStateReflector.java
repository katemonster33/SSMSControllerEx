package ssms.controller.reflection;

import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.title.TitleScreenState;
import com.fs.state.AppDriver;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.ArrayList;
import java.util.List;

public class TitleScreenStateReflector {
    Object cs;

    public TitleScreenStateReflector() {
        cs = AppDriver.getInstance().getState(TitleScreenState.STATE_ID);
    }

    public UIPanelAPI getMissionWidget() {
        return StarsectorBridges.get().titleScreenState.getMissionWidget(cs);
    }

    public Object getDialogType() {
        return StarsectorBridges.get().titleScreenState.getDialogType(cs);
    }

    public UIPanelAPI getMainMenu() {
        var widgets = new UIPanelReflector(getScreenPanel()).getChildItems();
        var titleWidget = (UIPanelAPI) widgets.get(0);
        return StarsectorBridges.get().titleScreenState.getMainMenu(titleWidget);
    }

    public UIPanelAPI getScreenPanel() {
        return StarsectorBridges.get().titleScreenState.getScreenPanel(cs);
    }

    public UIPanelAPI getOverlayPanelForCodex() {
        return StarsectorBridges.get().titleScreenState.getOverlayPanelForCodex(cs);
    }

    public Object getMainMenuMode() {
        var mainMenu = getMainMenu();
        return StarsectorBridges.get().titleScreenState.getMainMenuMode(mainMenu);
    }

    public List<ButtonAPI> getMainMenuButtons() {
        List<ButtonAPI> output = new ArrayList<>();
        var mainMenuPanel = new UIPanelReflector(getMainMenu());
        var mainMenuWidgets = mainMenuPanel.getChildPanels();
        if (!mainMenuWidgets.isEmpty()) {
            output.addAll(new UIPanelReflector(mainMenuWidgets.get(0)).getChildButtons());
        }
        return output;
    }
}
