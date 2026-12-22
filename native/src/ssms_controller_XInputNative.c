#include <windows.h>
#include <xinput.h>
#include <jni.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef DWORD (WINAPI *PFN_XInputGetState)(DWORD dwUserIndex, XINPUT_STATE *pState);
typedef DWORD (WINAPI *PFN_XInputSetState)(DWORD dwUserIndex, XINPUT_VIBRATION *pVibration);

static volatile LONG g_xinputInitState = 0; /* 0 = uninit, 1 = initializing, 2 = done */
static PFN_XInputGetState g_pXInputGetState = NULL;
static PFN_XInputSetState g_pXInputSetState = NULL;

static void ensureXInputLoaded(void) {
    LONG prev = InterlockedCompareExchange(&g_xinputInitState, 1, 0);
    if (prev == 0) {
        static const char *dllNames[] = {
            "xinput1_4.dll",
            "xinput1_3.dll",
            "xinput9_1_0.dll"
        };
        int i;
        for (i = 0; i < 3; i++) {
            HMODULE mod = LoadLibraryA(dllNames[i]);
            if (mod != NULL) {
                PFN_XInputGetState getState = (PFN_XInputGetState)GetProcAddress(mod, "XInputGetState");
                if (getState != NULL) {
                    g_pXInputGetState = getState;
                    g_pXInputSetState = (PFN_XInputSetState)GetProcAddress(mod, "XInputSetState");
                    break;
                }
                FreeLibrary(mod);
            }
        }
        InterlockedExchange(&g_xinputInitState, 2);
    } else {
        while (InterlockedCompareExchange(&g_xinputInitState, 2, 2) != 2) {
            Sleep(0);
        }
    }
}

JNIEXPORT jboolean JNICALL Java_ssms_controller_XInputNative_nIsAvailable(JNIEnv *env, jclass unused) {
    (void)env;
    (void)unused;
    ensureXInputLoaded();
    return g_pXInputGetState != NULL ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_ssms_controller_XInputNative_nGetState(JNIEnv *env, jclass unused, jint userIndex, jintArray outState) {
    XINPUT_STATE state;
    jint buf[8];

    (void)unused;
    ensureXInputLoaded();
    if (g_pXInputGetState == NULL) {
        return JNI_FALSE;
    }
    if (userIndex < 0 || userIndex >= XUSER_MAX_COUNT || outState == NULL) {
        return JNI_FALSE;
    }
    if ((*env)->GetArrayLength(env, outState) < 8) {
        return JNI_FALSE;
    }

    ZeroMemory(&state, sizeof(state));
    if (g_pXInputGetState((DWORD)userIndex, &state) != ERROR_SUCCESS) {
        return JNI_FALSE;
    }

    buf[0] = (jint)state.dwPacketNumber;
    buf[1] = (jint)(state.Gamepad.wButtons & 0xFFFF);
    buf[2] = (jint)(state.Gamepad.bLeftTrigger & 0xFF);
    buf[3] = (jint)(state.Gamepad.bRightTrigger & 0xFF);
    buf[4] = (jint)state.Gamepad.sThumbLX;
    buf[5] = (jint)state.Gamepad.sThumbLY;
    buf[6] = (jint)state.Gamepad.sThumbRX;
    buf[7] = (jint)state.Gamepad.sThumbRY;

    (*env)->SetIntArrayRegion(env, outState, 0, 8, buf);
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL Java_ssms_controller_XInputNative_nSetVibration(JNIEnv *env, jclass unused, jint userIndex, jint leftMotor, jint rightMotor) {
    XINPUT_VIBRATION vibration;

    (void)env;
    (void)unused;
    ensureXInputLoaded();
    if (g_pXInputSetState == NULL) {
        return JNI_FALSE;
    }
    if (userIndex < 0 || userIndex >= XUSER_MAX_COUNT) {
        return JNI_FALSE;
    }

    if (leftMotor < 0) leftMotor = 0;
    if (leftMotor > 65535) leftMotor = 65535;
    if (rightMotor < 0) rightMotor = 0;
    if (rightMotor > 65535) rightMotor = 65535;

    vibration.wLeftMotorSpeed = (WORD)leftMotor;
    vibration.wRightMotorSpeed = (WORD)rightMotor;

    return g_pXInputSetState((DWORD)userIndex, &vibration) == ERROR_SUCCESS ? JNI_TRUE : JNI_FALSE;
}

#ifdef __cplusplus
}
#endif
