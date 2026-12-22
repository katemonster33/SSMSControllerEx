package ssms.controller.reflection;

import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public final class WeaponGroupRowReflector {
    public static boolean isWeaponGroupRow(UIPanelAPI uiPanelAPI) {
        return StarsectorBridges.get().weaponGroupRowCls.isAssignableFrom(uiPanelAPI.getClass());
    }
}
