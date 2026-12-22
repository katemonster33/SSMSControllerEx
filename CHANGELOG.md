# Changelog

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
