package ssms.controller.reflection;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class InteractionDialogReflector extends UIPanelReflector {

    public InteractionDialogReflector(InteractionDialogAPI interactionDialogAPI) {
        super((UIPanelAPI) interactionDialogAPI);
    }

    public CoreUIAPI getCoreUI(InteractionDialogAPI interactionDialogAPI) {
        return StarsectorBridges.get().interactionDialog.getCoreUI(interactionDialogAPI);
    }

    public static InteractionDialogReflector getCurrentInstance() {
        var interactDialog = Global.getSector().getCampaignUI().getCurrentInteractionDialog();
        if (interactDialog != null) {
            return new InteractionDialogReflector(interactDialog);
        }
        return null;
    }

    public boolean isCoreUiOpen() {
        var coreUi = new UIPanelReflector((UIPanelAPI) StarsectorBridges.get().interactionDialog.getCoreUI((InteractionDialogAPI) panel));
        return coreUi.getParent() != null;
    }
}
