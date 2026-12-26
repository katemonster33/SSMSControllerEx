package ssms.controller;

import com.fs.starfarer.api.Global;
import org.lwjgl.input.Controller;
import ssms.controller.enums.AxisMapping;
import ssms.controller.enums.ButtonMapping;
import ssms.controller.enums.Indicators;

import java.util.Arrays;
import java.util.EnumMap;

/**
 * LWJGL {@link Controller} implementation backed directly by Windows XInput via JNI.
 * Bypasses JInput/DirectInput on Windows for XInput-compatible controllers (Xbox, ROG Ally, etc.).
 */
public class XInputController implements Controller {
    static final int BTN_A = 0;
    static final int BTN_B = 1;
    static final int BTN_X = 2;
    static final int BTN_Y = 3;
    static final int BTN_LB = 4;
    static final int BTN_RB = 5;
    static final int BTN_BACK = 6;
    static final int BTN_START = 7;
    static final int BTN_L3 = 8;
    static final int BTN_R3 = 9;
    static final int BUTTON_COUNT = 10;

    static final int AXIS_LEFT_X = 0;
    static final int AXIS_LEFT_Y = 1;
    static final int AXIS_RIGHT_X = 2;
    static final int AXIS_RIGHT_Y = 3;
    static final int AXIS_LEFT_TRIGGER = 4;
    static final int AXIS_RIGHT_TRIGGER = 5;
    static final int AXIS_COUNT = 6;

    private static final String[] BUTTON_NAMES = {
            "A", "B", "X", "Y", "Left Bumper", "Right Bumper", "Back", "Start", "Left Stick", "Right Stick"
    };
    private static final int[] BUTTON_MASKS = {
            XInputNative.A,
            XInputNative.B,
            XInputNative.X,
            XInputNative.Y,
            XInputNative.LEFT_SHOULDER,
            XInputNative.RIGHT_SHOULDER,
            XInputNative.BACK,
            XInputNative.START,
            XInputNative.LEFT_THUMB,
            XInputNative.RIGHT_THUMB
    };
    private static final String[] AXIS_NAMES = {
            "X Axis", "Y Axis", "X Rotation", "Y Rotation", "Z Axis", "Z Rotation"
    };
    private static final String[] RUMBLER_NAMES = {
            "Left Motor", "Right Motor"
    };

    private static final long DISCONNECTED_RETRY_NANOS = 500_000_000L; // 500 ms
    private static final long SLOT_SCAN_INTERVAL_NANOS = 50_000_000L; // 50 ms while searching for first active input

    private int userIndex;
    private final boolean autoSwitchSlot;
    private boolean connected;
    private boolean hasReceivedInput;
    private boolean hasLastPacket;
    private int lastPacketNumber;
    private long lastDisconnectedPollNanos;
    private long lastSlotScanNanos;

    private final boolean[] baselineSlotKnown = new boolean[XInputNative.MAX_USERS];
    private final int[] baselineSlotPackets = new int[XInputNative.MAX_USERS];

    private final int[] rawState = new int[XInputNative.STATE_ARRAY_LENGTH];
    private final int[] probeState = new int[XInputNative.STATE_ARRAY_LENGTH];
    private final boolean[] buttonStates = new boolean[BUTTON_COUNT];
    private final float[] axisValues = new float[AXIS_COUNT];
    private final float[] deadZones = new float[AXIS_COUNT];
    private float povX;
    private float povY;
    private float leftRumbler;
    private float rightRumbler;

    public XInputController(int userIndex, boolean autoSwitchSlot) {
        this.userIndex = userIndex;
        this.autoSwitchSlot = autoSwitchSlot;
        if (autoSwitchSlot) {
            recordBaselinePackets();
        }
        poll();
    }

    public int getUserIndex() {
        return userIndex;
    }

    public boolean isConnected() {
        return connected;
    }

    private void recordBaselinePackets() {
        for (int i = 0; i < XInputNative.MAX_USERS; i++) {
            if (XInputNative.getState(i, probeState)) {
                baselineSlotKnown[i] = true;
                baselineSlotPackets[i] = probeState[XInputNative.IDX_PACKET];
            } else {
                baselineSlotKnown[i] = false;
                baselineSlotPackets[i] = 0;
            }
        }
    }

    static boolean hasActiveInput(int[] state) {
        if (state[XInputNative.IDX_BUTTONS] != 0) return true;
        if (state[XInputNative.IDX_LEFT_TRIGGER] > 30 || state[XInputNative.IDX_RIGHT_TRIGGER] > 30) return true;
        if (Math.abs(state[XInputNative.IDX_THUMB_LX]) > 10000 || Math.abs(state[XInputNative.IDX_THUMB_LY]) > 10000) return true;
        if (Math.abs(state[XInputNative.IDX_THUMB_RX]) > 10000 || Math.abs(state[XInputNative.IDX_THUMB_RY]) > 10000) return true;
        return false;
    }

    private static float normalizeThumb(int raw, boolean invert) {
        float val = raw / 32767.0f;
        if (invert) {
            val = -val;
        }
        if (val > 1.0f) return 1.0f;
        if (val < -1.0f) return -1.0f;
        return val;
    }

    private static float normalizeTrigger(int raw) {
        if (raw <= 0) return 0.0f;
        if (raw >= 255) return 1.0f;
        return raw / 255.0f;
    }

    private void applyState(int[] state) {
        int packet = state[XInputNative.IDX_PACKET];
        if (!hasReceivedInput && hasActiveInput(state)) {
            hasReceivedInput = true;
        }
        lastPacketNumber = packet;
        hasLastPacket = true;

        int buttons = state[XInputNative.IDX_BUTTONS];
        for (int i = 0; i < BUTTON_COUNT; i++) {
            buttonStates[i] = (buttons & BUTTON_MASKS[i]) != 0;
        }

        axisValues[AXIS_LEFT_X] = normalizeThumb(state[XInputNative.IDX_THUMB_LX], false);
        axisValues[AXIS_LEFT_Y] = normalizeThumb(state[XInputNative.IDX_THUMB_LY], true);
        axisValues[AXIS_RIGHT_X] = normalizeThumb(state[XInputNative.IDX_THUMB_RX], false);
        axisValues[AXIS_RIGHT_Y] = normalizeThumb(state[XInputNative.IDX_THUMB_RY], true);
        axisValues[AXIS_LEFT_TRIGGER] = normalizeTrigger(state[XInputNative.IDX_LEFT_TRIGGER]);
        axisValues[AXIS_RIGHT_TRIGGER] = normalizeTrigger(state[XInputNative.IDX_RIGHT_TRIGGER]);

        boolean left = (buttons & XInputNative.DPAD_LEFT) != 0;
        boolean right = (buttons & XInputNative.DPAD_RIGHT) != 0;
        boolean up = (buttons & XInputNative.DPAD_UP) != 0;
        boolean down = (buttons & XInputNative.DPAD_DOWN) != 0;
        povX = (left == right) ? 0.0f : (right ? 1.0f : -1.0f);
        povY = (up == down) ? 0.0f : (down ? 1.0f : -1.0f);
    }

    private void clearState() {
        Arrays.fill(buttonStates, false);
        Arrays.fill(axisValues, 0.0f);
        povX = 0.0f;
        povY = 0.0f;
    }

    @Override
    public void poll() {
        long now = System.nanoTime();
        boolean shouldPollCurrent = connected || (now - lastDisconnectedPollNanos >= DISCONNECTED_RETRY_NANOS);
        if (shouldPollCurrent) {
            if (XInputNative.getState(userIndex, rawState)) {
                connected = true;
                applyState(rawState);
            } else {
                if (connected) {
                    org.apache.log4j.Logger logger = NativeLibraryLoader.getLogger();
                    if (logger != null) {
                        logger.info("XInput Controller " + (userIndex + 1) + " disconnected.");
                    }
                }
                connected = false;
                hasLastPacket = false;
                lastDisconnectedPollNanos = now;
                clearState();
            }
        }

        if (autoSwitchSlot && (!connected || !hasReceivedInput) && (now - lastSlotScanNanos >= SLOT_SCAN_INTERVAL_NANOS)) {
            lastSlotScanNanos = now;
            for (int slot = 0; slot < XInputNative.MAX_USERS; slot++) {
                if (slot == userIndex) continue;
                if (XInputNative.getState(slot, probeState)) {
                    boolean active = hasActiveInput(probeState);
                    if (!connected || active) {
                        org.apache.log4j.Logger logger = NativeLibraryLoader.getLogger();
                        if (logger != null) {
                            logger.info("Switching active XInput slot from " + (userIndex + 1) + " to " + (slot + 1));
                        }
                        userIndex = slot;
                        connected = true;
                        hasLastPacket = false;
                        if (active) {
                            hasReceivedInput = true;
                        }
                        baselineSlotKnown[slot] = true;
                        baselineSlotPackets[slot] = probeState[XInputNative.IDX_PACKET];
                        applyState(probeState);
                        break;
                    }
                    baselineSlotKnown[slot] = true;
                    baselineSlotPackets[slot] = probeState[XInputNative.IDX_PACKET];
                } else {
                    baselineSlotKnown[slot] = false;
                    baselineSlotPackets[slot] = 0;
                }
            }
        }
    }

    public static ControllerMapping createDefaultMapping(EnumMap<Indicators, String> indicators) {
        ControllerMapping mapping = new ControllerMapping();
        mapping.deviceName = "XInput Controller";
        mapping.indicatorProfile = "xbox360";
        if (indicators != null) {
            mapping.indicators = indicators;
        }

        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.A, BTN_A));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.B, BTN_B));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.X, BTN_X));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.Y, BTN_Y));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.L1, BTN_LB));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.R1, BTN_RB));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.Select, BTN_BACK));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.Start, BTN_START));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.L3, BTN_L3));
        mapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.R3, BTN_R3));

        mapping.mapAxis(new ControllerMapping.AxisData(AxisMapping.LeftStickX, null, AXIS_LEFT_X));
        mapping.mapAxis(new ControllerMapping.AxisData(AxisMapping.LeftStickY, null, AXIS_LEFT_Y));
        mapping.mapAxis(new ControllerMapping.AxisData(AxisMapping.RightStickX, null, AXIS_RIGHT_X));
        mapping.mapAxis(new ControllerMapping.AxisData(AxisMapping.RightStickY, null, AXIS_RIGHT_Y));
        mapping.mapAxis(new ControllerMapping.AxisData(AxisMapping.LeftTrigger, null, AXIS_LEFT_TRIGGER));
        mapping.mapAxis(new ControllerMapping.AxisData(AxisMapping.RightTrigger, null, AXIS_RIGHT_TRIGGER));

        mapping.mapPov(AxisMapping.DPadX);
        mapping.mapPov(AxisMapping.DPadY);
        return mapping;
    }

    @Override
    public String getName() {
        return "XInput Controller " + (userIndex + 1);
    }

    @Override
    public int getIndex() {
        return userIndex;
    }

    @Override
    public int getButtonCount() {
        return BUTTON_COUNT;
    }

    @Override
    public String getButtonName(int index) {
        return (index >= 0 && index < BUTTON_COUNT) ? BUTTON_NAMES[index] : "Unknown";
    }

    @Override
    public boolean isButtonPressed(int index) {
        return (index >= 0 && index < BUTTON_COUNT) && buttonStates[index];
    }

    @Override
    public float getPovX() {
        return povX;
    }

    @Override
    public float getPovY() {
        return povY;
    }

    @Override
    public float getDeadZone(int index) {
        return (index >= 0 && index < AXIS_COUNT) ? deadZones[index] : 0.0f;
    }

    @Override
    public void setDeadZone(int index, float zone) {
        if (index >= 0 && index < AXIS_COUNT) {
            deadZones[index] = zone;
        }
    }

    @Override
    public int getAxisCount() {
        return AXIS_COUNT;
    }

    @Override
    public String getAxisName(int index) {
        return (index >= 0 && index < AXIS_COUNT) ? AXIS_NAMES[index] : "Unknown";
    }

    @Override
    public float getAxisValue(int index) {
        if (index < 0 || index >= AXIS_COUNT) return 0.0f;
        float val = axisValues[index];
        if (Math.abs(val) < deadZones[index]) return 0.0f;
        return val;
    }

    @Override
    public float getXAxisValue() {
        return getAxisValue(AXIS_LEFT_X);
    }

    @Override
    public float getXAxisDeadZone() {
        return getDeadZone(AXIS_LEFT_X);
    }

    @Override
    public void setXAxisDeadZone(float zone) {
        setDeadZone(AXIS_LEFT_X, zone);
    }

    @Override
    public float getYAxisValue() {
        return getAxisValue(AXIS_LEFT_Y);
    }

    @Override
    public float getYAxisDeadZone() {
        return getDeadZone(AXIS_LEFT_Y);
    }

    @Override
    public void setYAxisDeadZone(float zone) {
        setDeadZone(AXIS_LEFT_Y, zone);
    }

    @Override
    public float getZAxisValue() {
        return getAxisValue(AXIS_LEFT_TRIGGER);
    }

    @Override
    public float getZAxisDeadZone() {
        return getDeadZone(AXIS_LEFT_TRIGGER);
    }

    @Override
    public void setZAxisDeadZone(float zone) {
        setDeadZone(AXIS_LEFT_TRIGGER, zone);
    }

    @Override
    public float getRXAxisValue() {
        return getAxisValue(AXIS_RIGHT_X);
    }

    @Override
    public float getRXAxisDeadZone() {
        return getDeadZone(AXIS_RIGHT_X);
    }

    @Override
    public void setRXAxisDeadZone(float zone) {
        setDeadZone(AXIS_RIGHT_X, zone);
    }

    @Override
    public float getRYAxisValue() {
        return getAxisValue(AXIS_RIGHT_Y);
    }

    @Override
    public float getRYAxisDeadZone() {
        return getDeadZone(AXIS_RIGHT_Y);
    }

    @Override
    public void setRYAxisDeadZone(float zone) {
        setDeadZone(AXIS_RIGHT_Y, zone);
    }

    @Override
    public float getRZAxisValue() {
        return getAxisValue(AXIS_RIGHT_TRIGGER);
    }

    @Override
    public float getRZAxisDeadZone() {
        return getDeadZone(AXIS_RIGHT_TRIGGER);
    }

    @Override
    public void setRZAxisDeadZone(float zone) {
        setDeadZone(AXIS_RIGHT_TRIGGER, zone);
    }

    @Override
    public int getRumblerCount() {
        return RUMBLER_NAMES.length;
    }

    @Override
    public String getRumblerName(int index) {
        return (index >= 0 && index < RUMBLER_NAMES.length) ? RUMBLER_NAMES[index] : "Unknown";
    }

    @Override
    public void setRumblerStrength(int index, float strength) {
        float clamped = Math.max(0.0f, Math.min(1.0f, strength));
        if (index == 0) {
            leftRumbler = clamped;
        } else if (index == 1) {
            rightRumbler = clamped;
        } else {
            return;
        }
        if (connected) {
            XInputNative.setVibration(userIndex, Math.round(leftRumbler * 65535.0f), Math.round(rightRumbler * 65535.0f));
        }
    }
}
