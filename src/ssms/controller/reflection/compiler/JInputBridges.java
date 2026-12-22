package ssms.controller.reflection.compiler;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime-compiled bridges for platform-specific LWJGL / JInput controller internals
 * (Windows DirectInput and Linux evdev). Compiled once per encountered runtime class
 * and cached thereafter so no repeated reflection occurs.
 */
public final class JInputBridges {

    public interface ControllerFieldsBridge {
        List<?> getAxes(Object controller);
        Object getTarget(Object controller);
    }

    public interface AxisObjectBridge {
        Object getObject(Object axis);
    }

    public interface ObjectInstanceBridge {
        int getInstance(Object obj);
    }

    public interface DirectInputTargetBridge {
        Object getDevice(Object target);
    }

    public interface DirectInputDeviceBridge {
        long getAddress(Object device);
    }

    public interface LinuxTargetBridge {
        Object getEventController(Object target);
    }

    public interface LinuxEventControllerBridge {
        Object getDevice(Object eventController);
    }

    public interface LinuxDeviceBridge {
        Object getInputId(Object device);
    }

    public interface LinuxInputIdBridge {
        int getVendor(Object inputId);
        int getProduct(Object inputId);
        int getVersion(Object inputId);
    }

    private static final Map<Class<?>, ControllerFieldsBridge> CONTROLLER_BRIDGES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, AxisObjectBridge> AXIS_BRIDGES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, ObjectInstanceBridge> INSTANCE_BRIDGES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, DirectInputTargetBridge> DI_TARGET_BRIDGES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, DirectInputDeviceBridge> DI_DEVICE_BRIDGES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, LinuxTargetBridge> LINUX_TARGET_BRIDGES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, LinuxEventControllerBridge> LINUX_EC_BRIDGES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, LinuxDeviceBridge> LINUX_DEVICE_BRIDGES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, LinuxInputIdBridge> LINUX_ID_BRIDGES = new ConcurrentHashMap<>();

    public static ControllerFieldsBridge controller(Class<?> cls) {
        return CONTROLLER_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(ControllerFieldsBridge.class)
                        .bindFieldGetter("getAxes", c, "axes")
                        .bindFieldGetter("getTarget", c, "target")
                        .compile(MethodHandles.lookup()));
    }

    public static AxisObjectBridge axis(Class<?> cls) {
        return AXIS_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(AxisObjectBridge.class)
                        .bindFieldGetter("getObject", c, "object")
                        .compile(MethodHandles.lookup()));
    }

    public static ObjectInstanceBridge axisObject(Class<?> cls) {
        return INSTANCE_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(ObjectInstanceBridge.class)
                        .bindFieldGetter("getInstance", c, "instance")
                        .compile(MethodHandles.lookup()));
    }

    public static DirectInputTargetBridge directInputTarget(Class<?> cls) {
        return DI_TARGET_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(DirectInputTargetBridge.class)
                        .bindFieldGetter("getDevice", c, "device")
                        .compile(MethodHandles.lookup()));
    }

    public static DirectInputDeviceBridge directInputDevice(Class<?> cls) {
        return DI_DEVICE_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(DirectInputDeviceBridge.class)
                        .bindFieldGetter("getAddress", c, "address")
                        .compile(MethodHandles.lookup()));
    }

    public static LinuxTargetBridge linuxTarget(Class<?> cls) {
        return LINUX_TARGET_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(LinuxTargetBridge.class)
                        .bindFieldGetter("getEventController", c, "eventController")
                        .compile(MethodHandles.lookup()));
    }

    public static LinuxEventControllerBridge linuxEventController(Class<?> cls) {
        return LINUX_EC_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(LinuxEventControllerBridge.class)
                        .bindFieldGetter("getDevice", c, "device")
                        .compile(MethodHandles.lookup()));
    }

    public static LinuxDeviceBridge linuxDevice(Class<?> cls) {
        return LINUX_DEVICE_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(LinuxDeviceBridge.class)
                        .bindFieldGetter("getInputId", c, "input_id")
                        .compile(MethodHandles.lookup()));
    }

    public static LinuxInputIdBridge linuxInputId(Class<?> cls) {
        return LINUX_ID_BRIDGES.computeIfAbsent(cls, c ->
                BridgeCompiler.forInterface(LinuxInputIdBridge.class)
                        .bindFieldGetter("getVendor", c, "vendor")
                        .bindFieldGetter("getProduct", c, "product")
                        .bindFieldGetter("getVersion", c, "version")
                        .compile(MethodHandles.lookup()));
    }
}
