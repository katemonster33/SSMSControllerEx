package ssms.controller.reflection;

import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CharacterSheetReflector extends UIPanelReflector {
    CoreUIAPI coreUIAPI;

    private CharacterSheetReflector(CoreUIAPI coreUIAPI, UIPanelAPI characterSheetObj) {
        super(characterSheetObj);
        this.coreUIAPI = coreUIAPI;
    }

    public CoreUIAPI getCoreUIAPI() {
        return coreUIAPI;
    }

    public static CharacterSheetReflector TryGet(CoreUIAPI coreUIAPI, UIPanelReflector panelReflector) {
        UIPanelAPI parentPanel = panelReflector.getPanel();
        if (parentPanel != null && StarsectorBridges.get().characterSheetCls.isAssignableFrom(parentPanel.getClass())) {
            return new CharacterSheetReflector(coreUIAPI, parentPanel);
        }
        return null;
    }

    public List<List<ButtonAPI>> getButtonRows() {
        List<List<ButtonAPI>> output = new ArrayList<>();
        var bridge = StarsectorBridges.get().characterSheet;
        var aptitudeRows = bridge.getAptitudeRows(panel);

        for (var row : aptitudeRows) {
            List<ButtonAPI> buttons = new ArrayList<>();
            var children = new UIPanelReflector((UIPanelAPI) row).getChildItems();
            if (!children.isEmpty() && children.get(0) instanceof UIPanelAPI uiPanelAPI) {
                var childrenOfChildren = new UIPanelReflector(uiPanelAPI).getChildItems();
                if (!childrenOfChildren.isEmpty() && childrenOfChildren.get(0) instanceof ButtonAPI buttonAPI) {
                    buttons.add(buttonAPI);
                }
            }
            Map<?, ?> buttonMap = bridge.getButtonsMap(row);
            for (Object obj : buttonMap.keySet()) {
                if (obj instanceof ButtonAPI buttonAPI) {
                    buttons.add(buttonAPI);
                }
            }
            if (!buttons.isEmpty()) {
                buttons.sort((ButtonAPI left, ButtonAPI right) -> (int) (left.getPosition().getX() - right.getPosition().getX()));
                output.add(buttons);
            }
        }
        return output;
    }
}
