package ssms.controller.reflection;

import com.fs.starfarer.api.combat.ShipEngineControllerAPI;
import ssms.controller.reflection.compiler.StarsectorBridges;

public class ShipEngineControllerReflection {
    static public float getEffectiveStrafeAcceleration(ShipEngineControllerAPI original) {
        return StarsectorBridges.get().shipEngineController.getEffectiveStrafeAcceleration(original);
    }
}
