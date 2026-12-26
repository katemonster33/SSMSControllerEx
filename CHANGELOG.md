# Changelog

## v2.2.1-RC1

- **Windows Native DLL Auto-Loading & Diagnostics**
  - Automatically loads `SSMSControllerExNative.dll` directly from `mods\SSMSControllerEx\native\windows\` on Windows (falling back to `java.library.path`), removing the manual copy step into `starsector-core\native\windows\`.
  - Verifies all required JNI entry points (`XInputNative` and `DirectInputDeviceEx`) at startup and logs the exact DLL load path plus all connected XInput controller slots found.
  - Displays a dismissible Title Screen error dialog (`NativeDllErrorUI`) if `SSMSControllerExNative.dll` is missing or outdated/missing required native methods, guiding users to extract the latest DLL and remove stale copies from `starsector-core\native\windows\`.
- **Steam Controller / Steam Input & Xbox Controller Fixes on Windows**
  - Fixed stale `InputScreenBase.controller` references across all registered screens and combat `BattleScope` after XInput hot-plug, controller reconnect, or remapping (`setActiveController` + `syncAllScreensController`), and removed the shadowing `controller` field in `MessageBoxScreen`.
  - Fixed XInput hot-plug so late-attaching controllers (such as Steam Input activating after Starsector launches) automatically upgrade off an idle JInput fallback device, while preserving explicit manual JInput selections in Controller Settings.
  - Prevented `XInputController` from locking onto idle/phantom virtual slots (e.g. Steam Input slot initialization packet bumps or stick drift noise) before real input is pressed, and lowered pre-input slot-scan latency to 50 ms.
- **DirectInput Fallback & Controller Database Fixes**
  - Hardened JInput auto-detection to skip non-gamepad/media-key HID sub-devices (fewer than 2 axes or fewer than 2 matched physical axes in legacy `settings.json` mappings, preventing bogus matches like 1-axis `Controller (XBOX 360 For Windows)` media-key entries).
  - Fixed `HandlerController` POV (`0xFF`) D-Pad mapping and shared-Z axis DirectInput trigger handling (`+a2`/`-a2`).
  - Added Windows wired Xbox Series X|S controller GUID (`030000005e040000120b000000000000`) to `data/config/gamecontrollerdb.txt`.

## v2.2.0

- **Starsector 0.98.5a Compatibility & Crash Fixes**
  - Fixed the combat omni-shield crash by replacing the broken obfuscated shield call with `ShieldAPI.ShieldType.OMNI`, and removed unsafe `(Ship)` casts in battle targeting.
  - Fixed broken Starsector UI and combat reflection references across warroom, dialog, button, character sheet, engine controller, and combat state handlers.
- **Runtime-Compiled JVM Bytecode Bridges Replacing Reflection**
  - Replaced runtime reflection across all reflector classes and external reflection call sites with runtime-compiled JVM bytecode bridges emitted once at startup via `MethodHandles.Lookup.defineClass`, improving reliability and removing reflection overhead.
- **Windows XInput Backend via JNI**
  - Added a native Windows XInput backend to `SSMSControllerExNative.dll` (`XInputNative` / `XInputController`) to fix ROG Ally and Windows Xbox controller detection issues by bypassing JInput/DirectInput when XInput is available.
  - Added automatic multi-slot switching, clean disconnect release handling, independent analog L/R triggers, rumble support, and 1 Hz hot-plug detection for Desktop/Auto to Gamepad mode switches (Linux/macOS and DirectInput fallback paths remain unchanged).
  - Updated Controller Settings UI to list both connected XInput slots and lazily initialized JInput controllers.
- **Save-Game Safety & Utility Mod Configuration**
  - Marked the mod as `"utility": "true"` alongside transient `CampaignRenderer` and `CampaignControllerListener` registration, allowing safe addition or removal on existing saves without mod-mismatch warnings.
- **Controller Database & Linux Documentation**
  - Switched controller mapping lookup to read SDL's `gamecontrollerdb.txt` directly (removing `controllerMappings.json`), added controller GUID logging, and expanded Linux/SteamOS setup instructions in `README.md`.
- **Build & Release Automation**
  - Updated `build.gradle.kts` to auto-detect Windows vs. Linux Starsector paths and added Gradle `package-release` / `github-release` tasks and GitHub Actions Windows native release packaging.
