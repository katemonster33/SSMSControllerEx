package ssms.controller.reflection;

import ssms.controller.reflection.compiler.StarsectorBridges;

public class ZoomTrackerReflector {
    Object zoomTrackerObj;

    public ZoomTrackerReflector(Object zoomTrackerObj) {
        this.zoomTrackerObj = zoomTrackerObj;
    }

    public void setZoom(float desiredZoom) {
        var bridge = StarsectorBridges.get().zoomTracker;
        bridge.setZoomA(zoomTrackerObj, desiredZoom);
        bridge.setZoomB(zoomTrackerObj, desiredZoom);
    }

    public float getZoom() {
        return StarsectorBridges.get().zoomTracker.getZoomA(zoomTrackerObj);
    }

    public void forceZoom(float desiredZoom) {
        var bridge = StarsectorBridges.get().zoomTracker;
        bridge.setZoomMax(zoomTrackerObj, desiredZoom);
        bridge.setZoomMin(zoomTrackerObj, desiredZoom);
    }
}
