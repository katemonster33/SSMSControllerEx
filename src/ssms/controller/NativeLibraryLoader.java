package ssms.controller;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;
import org.apache.log4j.Level;
import org.apache.log4j.Logger;

public final class NativeLibraryLoader {
    private static final String LIB_NAME = "SSMSControllerExNative";

    private static volatile boolean loaded = false;
    private static volatile String loadedSource = null;
    private static volatile String loadErrorTitle = null;
    private static volatile String loadErrorSummary = null;
    private static volatile String loadErrorFix = null;
    private static volatile boolean missingMethods = false;
    private static volatile boolean errorDismissed = false;

    private NativeLibraryLoader() {}

    static Logger getLogger() {
        try {
            if (Global.getSettings() != null) {
                Logger logger = Global.getLogger(SSMSControllerModPluginEx.class);
                logger.setLevel(Level.INFO);
                return logger;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void logInfo(String msg) {
        Logger logger = getLogger();
        if (logger != null) {
            logger.info(msg);
        }
    }

    private static void logWarn(String msg, Throwable ex) {
        Logger logger = getLogger();
        if (logger != null) {
            logger.warn(msg, ex);
        }
    }

    private static void logError(String msg) {
        Logger logger = getLogger();
        if (logger != null) {
            logger.error(msg);
        }
    }

    private static String findModBundledDllPath() {
        try {
            if (Global.getSettings() != null && Global.getSettings().getModManager() != null) {
                ModSpecAPI spec = Global.getSettings().getModManager().getModSpec(SSMSControllerModPluginEx.modId);
                if (spec != null && spec.getPath() != null && !spec.getPath().isEmpty()) {
                    String base = spec.getPath();
                    if (base.endsWith("/") || base.endsWith("\\")) {
                        base = base.substring(0, base.length() - 1);
                    }
                    String sep = System.getProperty("file.separator", "\\");
                    return base + sep + "native" + sep + "windows" + sep + LIB_NAME + ".dll";
                }
            }
        } catch (Throwable ex) {
            logWarn("Failed to resolve mod path for " + LIB_NAME + ": " + ex.getMessage(), ex);
        }
        return null;
    }

    static boolean isLoaded() {
        return loaded;
    }

    public static String getLoadedSource() {
        return loadedSource != null ? loadedSource : "unknown";
    }

    public static boolean hasLoadError() {
        return loadErrorSummary != null;
    }

    public static boolean isMissingMethods() {
        return missingMethods;
    }

    public static String getLoadErrorTitle() {
        return loadErrorTitle != null ? loadErrorTitle : "SSMSControllerEx - Native DLL Error";
    }

    public static String getLoadErrorSummary() {
        return loadErrorSummary;
    }

    public static String getLoadErrorFix() {
        return loadErrorFix;
    }

    public static boolean shouldShowErrorPopup() {
        return loadErrorSummary != null && !errorDismissed;
    }

    public static void dismissErrorPopup() {
        errorDismissed = true;
    }

    static void recordMissingMethods(String missingMethodDetails) {
        synchronized (NativeLibraryLoader.class) {
            if (missingMethods) {
                return;
            }
            missingMethods = true;
            String source = getLoadedSource();
            String details = (missingMethodDetails != null && !missingMethodDetails.isEmpty())
                    ? missingMethodDetails
                    : "required XInput / DirectInput native methods not found";
            loadErrorTitle = "SSMSControllerEx - Outdated Native DLL";
            loadErrorSummary = "Loaded " + LIB_NAME + ".dll (from " + source
                    + "), but it is missing required native methods (" + details + ").";
            loadErrorFix = "Please extract the full SSMSControllerEx release so mods\\SSMSControllerEx\\native\\windows\\"
                    + LIB_NAME + ".dll is up to date, and delete or replace any outdated " + LIB_NAME
                    + ".dll in starsector-core\\native\\windows\\. Without the updated DLL, Windows XInput "
                    + "(Xbox controllers, Steam Controller / Steam Input) will not work.";
            logError(loadErrorSummary + " " + loadErrorFix);
        }
    }

    static void recordLoadFailure(Throwable ex) {
        synchronized (NativeLibraryLoader.class) {
            if (loadErrorSummary != null) {
                return;
            }
            String details = (ex != null && ex.getMessage() != null && !ex.getMessage().isEmpty())
                    ? ex.getMessage()
                    : (ex != null ? ex.getClass().getSimpleName() : "unknown error");
            loadErrorTitle = "SSMSControllerEx - Missing Native DLL";
            loadErrorSummary = "Could not load " + LIB_NAME + ".dll (" + details + ").";
            loadErrorFix = "Please make sure mods\\SSMSControllerEx\\native\\windows\\" + LIB_NAME
                    + ".dll is present from the latest SSMSControllerEx release (or copy it to "
                    + "starsector-core\\native\\windows\\). Without this DLL, Windows XInput "
                    + "(Xbox controllers, Steam Controller / Steam Input) and DirectInput GUID lookup will not work.";
            logError(loadErrorSummary + " " + loadErrorFix);
        }
    }

    static void ensureLoaded() {
        if (loaded) {
            return;
        }
        synchronized (NativeLibraryLoader.class) {
            if (loaded) {
                return;
            }
            String modDllPath = findModBundledDllPath();
            if (modDllPath != null) {
                try {
                    System.load(modDllPath);
                    loaded = true;
                    loadedSource = modDllPath;
                    logInfo("Loaded " + LIB_NAME + ".dll from mod directory: " + modDllPath);
                    return;
                } catch (Throwable ex) {
                    logWarn("Could not load " + LIB_NAME + ".dll from mod directory (" + modDllPath + "), falling back to java.library.path: " + ex.getMessage(), ex);
                }
            }
            try {
                System.loadLibrary(LIB_NAME);
                loaded = true;
                loadedSource = "java.library.path";
                logInfo("Loaded " + LIB_NAME + ".dll from java.library.path.");
            } catch (Throwable ex) {
                recordLoadFailure(ex);
                throw ex;
            }
        }
    }
}
