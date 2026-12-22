package ssms.controller.reflection;

import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.campaign.CampaignState;
import com.fs.state.AppDriver;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class CampaignStateReflector {
    Object cs;
    static CampaignStateReflector instance;

    private CampaignStateReflector() {
        cs = AppDriver.getInstance().getState(CampaignState.STATE_ID);
    }

    public static CampaignStateReflector GetInstance() {
        if (instance == null) {
            instance = new CampaignStateReflector();
        }
        return instance;
    }

    public void refreshInstance() {
        cs = AppDriver.getInstance().getState(CampaignState.STATE_ID);
    }

    public float getZoomFactor() {
        return StarsectorBridges.get().campaignState.getZoomFactor(cs);
    }

    public UIPanelAPI getScreenPanel() {
        return StarsectorBridges.get().campaignState.getScreenPanel(cs);
    }

    public UIPanelAPI getOverlayPanelForCodex() {
        return StarsectorBridges.get().campaignState.getOverlayPanelForCodex(cs);
    }

    public CoreUIAPI getCoreUI() {
        return StarsectorBridges.get().campaignState.getCoreUI(cs);
    }
}
