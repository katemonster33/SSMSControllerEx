package ssms.controller.reflection;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipwideAIFlags;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.combat.CombatState;
import com.fs.state.AppDriver;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class CombatStateReflector {
    ZoomTrackerReflector zoomTracker;
    public Object cs;
    static CombatStateReflector instance;

    private CombatStateReflector() {
        cs = AppDriver.getInstance().getState(CombatState.STATE_ID);
    }

    public static CombatStateReflector GetInstance() {
        if (instance == null) instance = new CombatStateReflector();
        return instance;
    }

    public static CombatStateReflector newInstance() {
        return instance = new CombatStateReflector();
    }

    public void clearEntityToFollow() {
        StarsectorBridges.get().combatState.setEntityToFollow(cs, null);
    }

    public UIPanelAPI getWarroom() {
        return StarsectorBridges.get().combatState.getWarroom(cs);
    }

    public UIPanelAPI getDeploymentDialog() {
        return StarsectorBridges.get().combatState.getDeploymentDialog(cs);
    }

    public UIPanelAPI getWidgetPanel() {
        return StarsectorBridges.get().combatState.getWidgetPanel(cs);
    }

    public UIPanelAPI getRibbon() {
        return StarsectorBridges.get().combatState.getRibbon(cs);
    }

    public UIPanelAPI getOverlayPanelForCodex() {
        return StarsectorBridges.get().combatState.getOverlayPanelForCodex(cs);
    }

    public void setAutoOmniShield() {
        StarsectorBridges.get().combatState.setAutoOmniShield(true);
    }

    public void SetVideoFeedToShipTarget(ShipAPI shipTarget) {
        StarsectorBridges.get().combatState.setVideoFeedSource(cs, shipTarget);
    }

    protected boolean InitZoomTracker() {
        if (zoomTracker == null) {
            Object zt = StarsectorBridges.get().combatState.getZoomTracker(cs);
            if (zt == null) return false;
            zoomTracker = new ZoomTrackerReflector(zt);
        }
        return true;
    }

    public void ShowWarRoom() {
        StarsectorBridges.get().combatState.showWarroom(cs);
    }

    public void HideWarroom() {
        StarsectorBridges.get().combatState.hideWarroom(cs);
    }

    public void turnOffAutopilot() {
        StarsectorBridges.get().combatState.setAutopilot(cs, false);
    }

    public void ToggleAutoPilot() {
        var bridge = StarsectorBridges.get().combatState;
        bridge.setAutopilot(cs, !bridge.isAutopilotOn(cs));
    }

    public float getZoomFactor() {
        return StarsectorBridges.get().combatState.getZoomFactor(cs);
    }

    public ZoomTrackerReflector getZoomTracker() {
        if (!InitZoomTracker()) return null;
        return zoomTracker;
    }

    public void setZoomFactor(float desiredZoomFactor) {
        if (!InitZoomTracker()) return;
        if (getZoomFactor() == desiredZoomFactor) {
            return;
        }
        zoomTracker.setZoom(desiredZoomFactor);
    }

    public ShipwideAIFlags playerShipShieldAIFlags() {
        return StarsectorBridges.get().combatState.getPlayerShipShieldAIFlags(cs);
    }

    public void SetVideoFeedToPlayerShip() {
        SetVideoFeedToShipTarget(Global.getCombatEngine().getPlayerShip());
    }
}
