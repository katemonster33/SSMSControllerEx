package ssms.controller.reflection;

import ssms.controller.reflection.compiler.StarsectorBridges;

public class FleetMemberViewReflector {
    private FleetMemberViewReflector() {
    }

    public static Class<?> getFleetMemberViewClass() {
        return StarsectorBridges.get().fleetMemberViewCls;
    }

    public static boolean tryInit(Class<?> cls) {
        return StarsectorBridges.get().fleetMemberViewCls.isAssignableFrom(cls);
    }
}
