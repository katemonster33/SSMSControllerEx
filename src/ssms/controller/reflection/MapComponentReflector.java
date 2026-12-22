package ssms.controller.reflection;

import ssms.controller.reflection.compiler.StarsectorBridges;

public class MapComponentReflector {
    public static boolean isAssignableFrom(Class<?> cls) {
        return StarsectorBridges.get().mapComponentCls.isAssignableFrom(cls);
    }
}
