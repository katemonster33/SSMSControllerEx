package ssms.controller.reflection;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.ArrayList;
import java.util.List;

public class MapReflector extends UIPanelReflector {

    public MapReflector(UIPanelAPI mapObj) {
        super(mapObj);
    }

    public static boolean isAssignableFrom(Class<?> cls) {
        return StarsectorBridges.get().mapTabCls.isAssignableFrom(cls);
    }

    // gets the buttons visible when you click and hold a location on the map.
    public List<ButtonAPI> getButtons() {
        List<ButtonAPI> buttons = new ArrayList<>();
        try {
            buttons.addAll(getChildButtons(true));
        } catch (Throwable ex) {
            Global.getLogger(getClass()).error("Couldn't get buttons from map!", ex);
        }
        return buttons;
    }

    public UIPanelAPI getMap() {
        return StarsectorBridges.get().map.getMap(panel);
    }

    public UIPanelAPI getScroller() {
        return StarsectorBridges.get().map.getScroller(panel);
    }
}
