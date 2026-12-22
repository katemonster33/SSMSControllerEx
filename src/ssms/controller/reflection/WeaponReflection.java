package ssms.controller.reflection;

import com.fs.starfarer.api.combat.WeaponAPI;
import org.lwjgl.util.vector.Vector2f;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class WeaponReflection {
    public static void AimWeapon(WeaponAPI weapon, Vector2f targetLocation) {
        var bridge = StarsectorBridges.get().weaponAim;
        Object aimTracker = bridge.getAimTracker(weapon);
        if (aimTracker != null) {
            bridge.setAimTarget(aimTracker, targetLocation);
        }
    }
}
