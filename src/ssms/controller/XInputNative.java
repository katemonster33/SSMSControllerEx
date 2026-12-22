package ssms.controller;

import com.fs.starfarer.api.Global;

final class XInputNative {
    static final int MAX_USERS = 4;
    static final int STATE_ARRAY_LENGTH = 8;

    static final int IDX_PACKET = 0;
    static final int IDX_BUTTONS = 1;
    static final int IDX_LEFT_TRIGGER = 2;
    static final int IDX_RIGHT_TRIGGER = 3;
    static final int IDX_THUMB_LX = 4;
    static final int IDX_THUMB_LY = 5;
    static final int IDX_THUMB_RX = 6;
    static final int IDX_THUMB_RY = 7;

    static final int DPAD_UP = 0x0001;
    static final int DPAD_DOWN = 0x0002;
    static final int DPAD_LEFT = 0x0004;
    static final int DPAD_RIGHT = 0x0008;
    static final int START = 0x0010;
    static final int BACK = 0x0020;
    static final int LEFT_THUMB = 0x0040;
    static final int RIGHT_THUMB = 0x0080;
    static final int LEFT_SHOULDER = 0x0100;
    static final int RIGHT_SHOULDER = 0x0200;
    static final int A = 0x1000;
    static final int B = 0x2000;
    static final int X = 0x4000;
    static final int Y = 0x8000;

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private static native boolean nIsAvailable();
    private static native boolean nGetState(int userIndex, int[] outState);
    private static native boolean nSetVibration(int userIndex, int leftMotor, int rightMotor);

    static boolean isWindows() {
        String os = System.getProperty("os.name");
        return os != null && os.contains("Windows");
    }

    static boolean isAvailable() {
        if (!isWindows()) {
            return false;
        }
        if (!initialized) {
            synchronized (XInputNative.class) {
                if (!initialized) {
                    try {
                        System.loadLibrary("SSMSControllerExNative");
                        available = nIsAvailable();
                        if (!available) {
                            Global.getLogger(XInputNative.class).info("XInput DLL not available on this system; falling back to JInput/DirectInput.");
                        }
                    } catch (Throwable ex) {
                        available = false;
                        Global.getLogger(XInputNative.class).info("XInput native support unavailable (falling back to JInput/DirectInput): " + ex.getMessage());
                    } finally {
                        initialized = true;
                    }
                }
            }
        }
        return available;
    }

    static boolean getState(int userIndex, int[] outState) {
        if (!isAvailable()) {
            return false;
        }
        try {
            return nGetState(userIndex, outState);
        } catch (Throwable ex) {
            return false;
        }
    }

    static boolean setVibration(int userIndex, int leftMotor, int rightMotor) {
        if (!isAvailable()) {
            return false;
        }
        try {
            return nSetVibration(userIndex, leftMotor, rightMotor);
        } catch (Throwable ex) {
            return false;
        }
    }

    static int findFirstConnectedSlot() {
        if (!isAvailable()) {
            return -1;
        }
        int[] state = new int[STATE_ARRAY_LENGTH];
        for (int i = 0; i < MAX_USERS; i++) {
            if (getState(i, state)) {
                return i;
            }
        }
        return -1;
    }
}
