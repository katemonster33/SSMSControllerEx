package ssms.controller.reflection;

import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

import java.util.List;

public class ComboBoxReflector extends UIPanelReflector {

    public ComboBoxReflector(float width, String text, List<String> items, String selectedItem) {
        super(StarsectorBridges.get().comboBox.create(width, text, items));
    }

    public static boolean tryInit(Class<?> cls) {
        return StarsectorBridges.get().comboBoxCls.isAssignableFrom(cls);
    }

    public String getSelected() {
        return StarsectorBridges.get().comboBox.getSelected(getPanel());
    }

    public void setSelected(String str) {
        StarsectorBridges.get().comboBox.setSelected(getPanel(), str);
    }
}
