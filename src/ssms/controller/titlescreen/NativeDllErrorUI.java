package ssms.controller.titlescreen;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.Pair;
import kotlin.Unit;
import lunalib.backend.ui.components.base.LunaUIBaseElement;
import lunalib.backend.ui.components.base.LunaUIButton;
import lunalib.lunaUI.panel.LunaBaseCustomPanelPlugin;
import org.lwjgl.input.Keyboard;
import org.lwjgl.util.input.ControllerAdapter;
import ssms.controller.*;
import ssms.controller.enums.Indicators;
import ssms.controller.enums.LogicalButtons;
import ssms.controller.reflection.TitleScreenStateReflector;

import java.util.ArrayList;
import java.util.List;

/**
 * Displays a modal warning box on the Title Screen when SSMSControllerExNative.dll
 * could not be loaded or is outdated / missing required native methods.
 */
public class NativeDllErrorUI extends InputScreenBase {
    public static final String ID = "NativeDllError";

    private NativeDllErrorPanel errorPanel = null;
    private boolean dismissed = false;

    private class NativeDllErrorPanel extends LunaBaseCustomPanelPlugin {
        private final UIPanelAPI parentPanel;
        private final CustomPanelAPI subpanel;

        NativeDllErrorPanel(UIPanelAPI parentPanel) {
            this.parentPanel = parentPanel;
            this.subpanel = Global.getSettings().createCustom(660f, 320f, this);
            this.subpanel.getPosition().inMid();
            initFromScript(this.subpanel);
            this.parentPanel.addComponent(this.subpanel);
        }

        @Override
        public void init() {
            float width = getPanel().getPosition().getWidth();
            float height = getPanel().getPosition().getHeight();

            var textElem = panel.createUIElement(width - 24f, height - 64f, true);
            textElem.addSectionHeading(
                    NativeLibraryLoader.getLoadErrorTitle(),
                    Misc.getNegativeHighlightColor(),
                    Misc.getDarkPlayerColor(),
                    Alignment.MID,
                    0f);

            String summary = NativeLibraryLoader.getLoadErrorSummary();
            if (summary != null) {
                textElem.addPara(summary, Misc.getNegativeHighlightColor(), 12f);
            }

            String fix = NativeLibraryLoader.getLoadErrorFix();
            if (fix != null) {
                textElem.addPara(fix, Misc.getTextColor(), 12f);
            }

            textElem.addPara("Press OK, ESC, or Enter to dismiss this message and continue.", Misc.getGrayColor(), 14f);
            textElem.getPosition().inTL(12f, 10f);
            panel.addUIElement(textElem);

            var btnElem = subpanel.createUIElement(140f, 38f, false);
            btnElem.getPosition().inBMid(8f);
            getPanel().addUIElement(btnElem);

            LunaUIButton okBtn = new LunaUIButton(false, false, 120f, 28f, "OK", "0", subpanel, btnElem);
            if (okBtn.getButtonText() != null) {
                okBtn.getButtonText().setText("OK");
                okBtn.getButtonText().getPosition().inTL(
                        okBtn.getButtonText().getPosition().getWidth() / 2 - okBtn.getButtonText().computeTextWidth(okBtn.getButtonText().getText()) / 2,
                        okBtn.getButtonText().getPosition().getHeight() - okBtn.getButtonText().computeTextHeight(okBtn.getButtonText().getText()) / 2);
            }
            okBtn.getPosition().inMid();
            okBtn.onClick((LunaUIBaseElement elem, InputEventAPI evt) -> {
                dismiss();
                return Unit.INSTANCE;
            });
        }

        void cleanup() {
            if (parentPanel != null && getPanel() != null) {
                parentPanel.removeComponent(getPanel());
            }
        }
    }

    private void dismiss() {
        if (dismissed) {
            return;
        }
        dismissed = true;
        NativeLibraryLoader.dismissErrorPopup();
        String nextScreen = TitleScreenUI.ID;
        if (SSMSControllerModPluginEx.controller != null
                && SSMSControllerModPluginEx.controller.mapping == null
                && !(SSMSControllerModPluginEx.controller.controller instanceof ControllerAdapter)) {
            nextScreen = AutoMapperUI.ID;
        }
        InputScreenManager.getInstance().transitionToScope(InputScopeBase.ID, new Object[]{}, nextScreen, new Object[]{});
    }

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public void activate(Object... args) {
        dismissed = false;
        indicators = null;
        errorPanel = new NativeDllErrorPanel(new TitleScreenStateReflector().getScreenPanel());
    }

    @Override
    public List<Pair<Indicators, String>> getIndicators() {
        if (indicators == null) {
            indicators = new ArrayList<>();
            if (controller != null && controller.mapping != null) {
                addButtonPressHandler("Dismiss", LogicalButtons.A, (float advance) -> dismiss());
                addButtonPressHandler("Dismiss", LogicalButtons.B, (float advance) -> dismiss());
            }
        }
        return indicators;
    }

    @Override
    public void processInputEvents(List<InputEventAPI> events) {
        for (InputEventAPI evt : events) {
            if (evt.isKeyDownEvent() && (evt.getEventValue() == Keyboard.KEY_ESCAPE
                    || evt.getEventValue() == Keyboard.KEY_RETURN
                    || evt.getEventValue() == Keyboard.KEY_SPACE)) {
                evt.consume();
                dismiss();
                return;
            }
        }
    }

    @Override
    public void deactivate() {
        if (errorPanel != null) {
            errorPanel.cleanup();
            errorPanel = null;
        }
    }
}
