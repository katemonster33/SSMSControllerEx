/*
 * Copyright (C) 2020 Malte Schulze.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library;  If not, see 
 * <https://www.gnu.org/licenses/>.
 */
package ssms.controller;

import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.util.Pair;
import lunalib.lunaSettings.LunaSettingsListener;
import org.jetbrains.annotations.NotNull;
import ssms.controller.campaign.*;
import ssms.controller.combat.*;
import ssms.controller.enums.*;
import ssms.controller.generic.CodexUI;
import ssms.controller.generic.MessageBoxScreen;
import ssms.controller.reflection.*;
import ssms.controller.reflection.compiler.JInputBridges;
import ssms.controller.reflection.compiler.StarsectorBridges;
import ssms.controller.steering.SteeringController;
import ssms.controller.steering.SteeringController_Cardinal;
import ssms.controller.steering.SteeringController_FreeFlight;
import ssms.controller.titlescreen.*;
import ssms.controller.generic.LoadGameUI;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;

import java.io.IOException;
import java.util.*;
import java.util.regex.*;
import java.net.JarURLConnection;

import org.apache.log4j.Level;
import org.apache.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.lwjgl.input.Controller;
import org.lwjgl.input.Controllers;
import lunalib.lunaSettings.LunaSettings;

/**
 * Sets up configuration and application scoped persistency for the mod.
 * 
 * @author Malte Schulze
 */
public final class SSMSControllerModPluginEx extends BaseModPlugin {

    public static final String modId = "SSMSControllerEx";
    static public HandlerController controller = new HandlerController();
    static HashMap<String, EnumMap<Indicators, String>> indicatorsByController;
    private static JSONObject oldMappingsJson;
    private static ControllerMappingRecord[] controllerMappingDB;

    static public EnumMap<Indicators,String> defaultIndicators;
    static boolean useCardinalSteering = false;
    private static long lastXInputHotplugCheckNanos = 0L;
    private static final long XINPUT_HOTPLUG_INTERVAL_NANOS = 1_000_000_000L; // 1 second
    private static boolean preferXInputHotplug = true;

    public static void setActiveController(HandlerController newController) {
        controller = newController != null ? newController : new HandlerController();
        InputScreenManager.getInstance().syncAllScreensController();
    }

    public static SteeringController createDefaultSteering() {
        if(useCardinalSteering) {
            return new SteeringController_Cardinal();
        } else {
            return new SteeringController_FreeFlight();
        }
    }

    List<String> getAllClasses() throws IOException {
        List<String> allClasses = new ArrayList<>();
        var classLoader = Thread.currentThread().getContextClassLoader();
        var resources = classLoader.getResources("com/fs/starfarer/ui");
        while (resources.hasMoreElements()) {
            var resource = resources.nextElement();
            if (Objects.equals(resource.getProtocol(), "jar")) {
                var jarConnection = (JarURLConnection) resource.openConnection();
                var jarFile = jarConnection.getJarFile();
                var entries = jarFile.entries();

                while (entries.hasMoreElements()) {
                    var entry = entries.nextElement();
                    var entryName = entry.getName();
                    if(entryName.endsWith(".class")) {
                        allClasses.add(entryName.replace('/', '.').substring(0, entryName.length() - 6));
                    }
                }
            }
        }
        return allClasses;
    }

    @Override
    public void onApplicationLoad() throws Exception {
        JSONObject obj = Global.getSettings().loadJSON("data/config/settings.json", "SSMSControllerEx");
        if(obj == null) {
            Global.getLogger(getClass()).error("no settings!!!");
            return;
        }
        var boolTmp = LunaSettings.getBoolean(modId, "useCardinalSteering");
        if(boolTmp != null) {
            useCardinalSteering = boolTmp;
        }
        MainCampaignUI.directShipControlMode = Objects.equals(LunaSettings.getString(modId, "defaultCampaignControlMode"), "JoystickOnly");

        LunaSettings.addSettingsListener(new LunaSettingsListener() {
            @Override
            public void settingsChanged(@NotNull String s) {
                if(s.equals(modId)) {
                    var boolTmp = LunaSettings.getBoolean(SSMSControllerModPluginEx.modId, "useCardinalSteering");
                    if (boolTmp != null) {
                        useCardinalSteering = boolTmp;
                    }

                    MainCampaignUI.directShipControlMode = Objects.equals(LunaSettings.getString(modId, "defaultCampaignControlMode"), "JoystickOnly");
                }
            }
        });

        StarsectorBridges.init(getAllClasses());
        Global.getLogger(InputShim.class).setLevel(Level.ERROR);
        oldMappingsJson = obj.getJSONObject("controllerMappings");
        indicatorsByController = configureSettingsApplicationController(obj.getJSONObject("graphics"));

        try {
            InputShim.install();
        } catch(Throwable ex) {
            Global.getLogger(getClass()).fatal("Couldn't install input shim!", ex);
        }
        defaultIndicators = indicatorsByController.get("xbox360");

        reconnectController();
        
        InputScreenManager man = InputScreenManager.getInstance();
        
        man.registerScope(new InputScopeBase());
        man.registerScope(new BattleScope());
        
        man.registerScreen(new InputScreenBase());
        man.registerScreen(new BattleSteeringScreen());
        man.registerScreen(new BattleTargetingScreen());
        man.registerScreen(new BattleMenuScreen());
        man.registerScreen(new TitleScreenUI());
        man.registerScreen(new AutoMapperUI());
        man.registerScreen(new MainCampaignUI());
        man.registerScreen(new DialogUI());
        man.registerScreen(new MessageBoxScreen());
        man.registerScreen(new BattleDeploymentScreen());
        man.registerScreen(new WarroomScreen());
        man.registerScreen(new TradeScreen());
        man.registerScreen(new CargoStackPickerScreen());
        man.registerScreen(new GenericCampaignTabUI());
        man.registerScreen(new MissionScreenUI());
        man.registerScreen(new LoadGameUI());
        man.registerScreen(new NewGameUI());
        man.registerScreen(new ControllerSettingsUI());
        man.registerScreen(new NativeDllErrorUI());
        man.registerScreen(new CodexUI());
        man.registerScreen(new CampaignTransitionUI());
    }

    static ControllerMappingRecord[] loadControllerMappingDatabase() {
        List<ControllerMappingRecord> records = new ArrayList<ControllerMappingRecord>();
        try {
            String dbText = Global.getSettings().loadText("data/config/gamecontrollerdb.txt", "SSMSControllerEx");
            dbText = dbText.replace("\r", ""); // get rid of the carriage return to make line endings the same regardless of the soure system
            String[] dbLines = dbText.split("\n");
            for(int i = 0; i < dbLines.length; i++) {
                if(Pattern.compile("^[\t ]*$").matcher(dbLines[i]).find() || Pattern.compile("^[\t ]*#").matcher(dbLines[i]).find())
                    continue;

                records.add(ControllerMappingRecord.parse(dbLines[i]));
            }
        } catch(Exception ex) {
            Global.getLogger(SSMSControllerModPluginEx.class).log(Level.FATAL, "Couldn't read controller button mappings!", ex);
        }
        ControllerMappingRecord[] result = new ControllerMappingRecord[records.size()];
        records.toArray(result);
        return result;
    }

    @NotNull
    private static ControllerMapping createControllerMappingFromDB(ControllerMappingRecord mappingRecord) {
        ControllerMapping newMapping = new ControllerMapping();
        for(int i = 0; i < mappingRecord.getButtons().length; i++){
            newMapping.mapButton(new ControllerMapping.ButtonData(mappingRecord.getButtons()[i].getButtonMapping(), mappingRecord.getButtons()[i].getNumber()));
        }

        for(int i = 0; i < mappingRecord.getAxes().length; i++){
            newMapping.mapAxis(new ControllerMapping.AxisData(mappingRecord.getAxes()[i].getAxisMapping(), null, mappingRecord.getAxes()[i].getNumber()));
        }

        for(int i = 0; i < mappingRecord.getPOVs().length; i++){
            switch(mappingRecord.getPOVs()[i].getPOVMapping()) {
                case DPadDown, DPadUp -> newMapping.mapPov(AxisMapping.DPadY);
                case DPadLeft, DPadRight -> newMapping.mapPov(AxisMapping.DPadX);
            }
        }

        // TODO: make indicators based off controller name somehow??
        newMapping.indicatorProfile = "xbox360";
        return newMapping;
    }

    @Override
    public void onGameLoad(boolean newGame) {
        InputScreenManager.getInstance().transitionToScreen(CampaignTransitionUI.ID);
        Global.getSector().addTransientScript(new CampaignControllerListener());
        Global.getSector().getListenerManager().removeListenerOfClass(CampaignRenderer.class); //remove non-transient listener, if one exists
        Global.getSector().getListenerManager().addListener(new CampaignRenderer(), true);
    }

    @NotNull
    private static ControllerMapping createMappingFromLegacyJson(String devName, JSONObject deviceMappings) throws JSONException {
        ControllerMapping newMapping = new ControllerMapping();
        newMapping.deviceName = devName;
        if(deviceMappings.has("indicatorProfile")) newMapping.indicatorProfile = deviceMappings.getString("indicatorProfile");
        JSONArray deviceButtons = deviceMappings.getJSONArray("buttons");

        if(deviceButtons != null) {
            for(int btnIdx = 0; btnIdx < deviceButtons.length(); btnIdx++) {
                String btnName = deviceButtons.getString(btnIdx);
                try {
                    var btn = Enum.valueOf(LogicalButtons.class, btnName);
                    newMapping.mapButton(new ControllerMapping.ButtonData(ButtonMapping.fromButton(btn), btnIdx));
                } catch(IllegalArgumentException e) {
                    Global.getLogger(SSMSControllerModPluginEx.class).warn("Couldn't match button enum from string: " + btnName);
                }
            }
        }
        JSONObject deviceAxes = deviceMappings.getJSONObject("axes");

        if(deviceAxes != null) {
            for(var axisMapping : AxisMapping.values()) {
                var mappingString = axisMapping.toString();
                if(deviceAxes.has(mappingString)) {
                    newMapping.mapAxis(new ControllerMapping.AxisData(axisMapping, Enum.valueOf(AxisId.class, deviceAxes.getString(mappingString)), -1));
                }
            }
        }
        return newMapping;
    }

    private HashMap<String, EnumMap<Indicators, String>> configureSettingsApplicationController(JSONObject graphicsObject) {
        HashMap<String, EnumMap<Indicators, String>> output = new HashMap<>();
        try {
            JSONArray names = graphicsObject.names();
            for (int i =0; i < names.length(); i++) {
                String controllerName = names.getString(i);
                if(controllerName == null) continue;
                JSONObject obj = graphicsObject.getJSONObject(controllerName);
                if(obj == null) continue;
                JSONArray indicatorNames = obj.names();
                EnumMap<Indicators, String> controllerIndicators = new EnumMap<>(Indicators.class);
                for(int nameIndex = 0; nameIndex < indicatorNames.length(); nameIndex++) {
                    String indicatorName = indicatorNames.getString(nameIndex);
                    String filePath = obj.getString(indicatorName);
                    if(filePath == null) continue;
                    else if(filePath.contains("graphics/indicators")) {
                        Indicators ind = Enum.valueOf(Indicators.class, indicatorName);
                        controllerIndicators.put(ind, filePath);
                    }
                }
                output.put(controllerName, controllerIndicators);
                //Global.getLogger(SSMSControllerModPlugin.class).log(Level.ERROR, "Found "+imagesFound+" .png images for indicators in repo \""+repo.Ó00000+"\".");
            }
        } catch(JSONException je) {
            Global.getLogger(getClass()).log(Level.ERROR, "Failed to parse indicators from settings.json: " + je.getMessage());
        }
        if(output.isEmpty()) {
            Global.getLogger(getClass()).log(Level.ERROR, "Did not parse any indicators from settings.json!");
        }
        return output;
    }

    static public List<XInputController> getConnectedXInputControllers() {
        List<XInputController> connected = new ArrayList<>();
        if (!XInputNative.isAvailable()) {
            return connected;
        }
        int[] state = new int[XInputNative.STATE_ARRAY_LENGTH];
        XInputController activeXInput = (controller != null && controller.controller instanceof XInputController)
                ? (XInputController) controller.controller
                : null;
        for (int slot = 0; slot < XInputNative.MAX_USERS; slot++) {
            if (XInputNative.getState(slot, state)) {
                if (activeXInput != null && activeXInput.getUserIndex() == slot) {
                    connected.add(activeXInput);
                } else {
                    connected.add(new XInputController(slot, false));
                }
            }
        }
        return connected;
    }

    static public void ensureJInputInitialized() throws Exception {
        if (!Controllers.isCreated()) {
            Controllers.create();
            Controllers.poll();
        }
    }

    static HandlerController createXInputHandler(XInputController xinputCon) {
        EnumMap<Indicators, String> indicators = indicatorsByController != null
                ? indicatorsByController.get("xbox360")
                : defaultIndicators;
        ControllerMapping map = XInputController.createDefaultMapping(indicators);
        xinputCon.poll();
        return new HandlerController(xinputCon, map);
    }

    /**
     * Periodically checks for a newly connected Windows XInput controller when XInput is not yet active
     * (e.g., Steam Input attaching after launch, wireless Xbox controller turning on late, or ROG Ally
     * switching from Desktop/Auto mode to Gamepad mode after Starsector launched).
     * Respects explicit manual selection of a JInput controller from Controller Settings.
     * No-op on Linux/macOS or when XInput native support is unavailable.
     */
    static public boolean pollXInputHotplug() {
        if (!XInputNative.isAvailable() || !preferXInputHotplug) {
            return false;
        }
        if (controller != null && controller.controller instanceof XInputController) {
            return false;
        }
        long now = System.nanoTime();
        if (now - lastXInputHotplugCheckNanos < XINPUT_HOTPLUG_INTERVAL_NANOS) {
            return false;
        }
        lastXInputHotplugCheckNanos = now;

        boolean hasMappedFallback = controller != null && controller.mapping != null;
        List<Integer> connectedSlots = XInputNative.getConnectedSlots();
        int chosenSlot = -1;
        if (!hasMappedFallback || !controller.hasReceivedInput()) {
            if (!connectedSlots.isEmpty()) {
                chosenSlot = connectedSlots.get(0);
            }
        } else {
            int[] state = new int[XInputNative.STATE_ARRAY_LENGTH];
            for (int slot : connectedSlots) {
                if (XInputNative.getState(slot, state) && XInputController.hasActiveInput(state)) {
                    chosenSlot = slot;
                    break;
                }
            }
        }
        if (chosenSlot != -1) {
            Logger logger = Global.getLogger(SSMSControllerModPluginEx.class);
            logger.setLevel(Level.INFO);
            for (int slot : connectedSlots) {
                logger.info("Found XInput controller: XInput Controller " + (slot + 1) + " (slot " + slot + ")");
            }
            XInputController xinput = new XInputController(chosenSlot, true);
            setActiveController(createXInputHandler(xinput));
            logger.info("Hot-plugged XInput controller detected [" + xinput.getName() + "] (" + connectedSlots.size() + " XInput controller(s) connected), switching active controller.");
            return true;
        }
        return false;
    }

    static public void reconnectController() throws Exception{
         reconnectController(null);
    }
    
    static public void reconnectController(Controller controllerToConnect) throws Exception {
        //only works during application start lwjgl does not refresh the list if connection status changes.
        Logger logger = Global.getLogger(SSMSControllerModPluginEx.class);
        logger.setLevel(Level.INFO);

        if (controllerToConnect instanceof XInputController xinput) {
            preferXInputHotplug = true;
            setActiveController(createXInputHandler(xinput));
            logger.info("Connected to XInput controller [" + xinput.getName() + "], mappings associated successfully!");
            return;
        }

        if (controllerToConnect == null) {
            preferXInputHotplug = true;
            if (XInputNative.isAvailable()) {
                List<Integer> connectedSlots = XInputNative.getConnectedSlots();
                if (!connectedSlots.isEmpty()) {
                    for (int s : connectedSlots) {
                        logger.info("Found XInput controller: XInput Controller " + (s + 1) + " (slot " + s + ")");
                    }
                    int slot = connectedSlots.get(0);
                    XInputController xinput = new XInputController(slot, true);
                    setActiveController(createXInputHandler(xinput));
                    logger.info("Identified XInput controller [" + xinput.getName() + "] (" + connectedSlots.size() + " XInput controller(s) connected), bypassing JInput/DirectInput.");
                    return;
                }
                logger.info("XInput is available (loaded from " + NativeLibraryLoader.getLoadedSource() + "), but 0 XInput controllers were found across slots 0-3; falling back to JInput.");
            }
        } else {
            preferXInputHotplug = false;
        }

        if ( Controllers.isCreated() ) Controllers.destroy();
        Controllers.create();
        Controllers.poll();
        HandlerController selectedController = null;
        
        //"Controller (XBOX 360 For Windows)"
        /*
        buttons:
        0 - A
        1 - B
        2 - X
        3 - Y
        4 - left bumper
        5 - right bumper
        6 - back
        7 - start
        8 - left stick
        9 - right stick
        axis:
        X Axis: left stick, left -1 to right 1
        Y Axis: left stick, top -1 to bottom 1
        X Rotation: right stick, left -1 to right 1
        Y Rotation: right stick, top -1 to bottom 1
        Z Axis: sum of triggers, left trigger adds up to 1 and right trigger removes up to 1
        */
        for ( int i = 0; i < Controllers.getControllerCount(); i++ ) {
            Controller con = Controllers.getController(i);
            String controllerGuid = getControllerGuid(con);
            logger.info("Found controller: "+con.getName() + " (GUID: " + controllerGuid + ")");
            StringBuilder axesInfo = new StringBuilder(" with axes: ");
            for ( int j = 0; j < con.getAxisCount(); j++ ) {
                if(j != 0) axesInfo.append(", ");
                axesInfo.append(con.getAxisName(j));
            }
            logger.info(axesInfo);
            StringBuilder buttonsInfo = new StringBuilder(" with buttons: ");
            for ( int j = 0; j < con.getButtonCount(); j++ ) {
                if(j != 0) buttonsInfo.append(", ");
                buttonsInfo.append(con.getButtonName(j));
            }
            logger.info(buttonsInfo);
            StringBuilder rumblersInfo = new StringBuilder(" with rumblers: ");
            for ( int j = 0; j < con.getRumblerCount(); j++ ) {
                if(j != 0) rumblersInfo.append(", ");
                rumblersInfo.append(con.getRumblerName(j));
            }
            logger.info(rumblersInfo);
        }
        if ( oldMappingsJson != null || controllerMappingDB != null ) {
            for ( int i = 0; i < Controllers.getControllerCount(); i++ ) {
                Controller con = Controllers.getController(i);
                if(controllerToConnect != null && con.getIndex() != controllerToConnect.getIndex()) {
                    continue;
                }
                if(con.getButtonCount() == 0) {
                    continue;
                }
                if (controllerToConnect == null && con.getAxisCount() < 2) {
                    if (oldMappingsJson != null && oldMappingsJson.has(con.getName())) {
                        logger.info("Skipping non-gamepad JInput device [" + con.getName() + "] during auto-detection (axes=" + con.getAxisCount() + ", buttons=" + con.getButtonCount() + ").");
                    }
                    continue;
                }
                ControllerMapping conMap = null;
                boolean matchedLegacyConfig = false;
                String guid = getControllerGuid(con);
                if (guid != null) {
                    if(controllerMappingDB == null) {
                        controllerMappingDB = loadControllerMappingDatabase();
                    }
                    for(int dbRecordIndex = 0; dbRecordIndex < controllerMappingDB.length; dbRecordIndex++){
                        if(controllerMappingDB[dbRecordIndex].getPlatform().equals(getPlatformString()) && controllerMappingDB[dbRecordIndex].getGUID().equals(guid)){
                            conMap = createControllerMappingFromDB(controllerMappingDB[dbRecordIndex]);
                            if(System.getProperty("os.name").contains("Windows")) {
                                convertAxisInstanceToIdx(conMap, con);
                            }
                            Global.getLogger(SSMSControllerModPluginEx.class).log(Level.INFO, "Successfully matched controller GUID in database [" + guid + "]");
                            break;
                        }
                    }
                }
                if(conMap == null) {
                    //String conName = con.getName(); //new StringBuilder(con.getName()).append("(").append(con.getAxisCount()).append(",").append(con.getButtonCount()).append(")").toString();
                    if(oldMappingsJson != null && oldMappingsJson.has(con.getName())) {
                        var obj = oldMappingsJson.getJSONObject(con.getName());
                        conMap = createMappingFromLegacyJson(con.getName(), obj);
                        conMap.indicators = indicatorsByController.get(conMap.indicatorProfile);
                        matchedLegacyConfig = true;
                        Global.getLogger(SSMSControllerModPluginEx.class).log(Level.INFO, "Successfully matched controller name in legacy config [" + con.getName() + "]");
                    }
                }
                if ( conMap != null ) {
                    con.poll();
                    HandlerController candidate = new HandlerController(con, conMap);
                    if (controllerToConnect == null && matchedLegacyConfig && candidate.getMappedPhysicalAxisCount() < 2) {
                        logger.info("Skipping legacy config match for JInput device [" + con.getName() + "]: matched fewer than 2 physical axes (found " + candidate.getMappedPhysicalAxisCount() + ").");
                        continue;
                    }
                    selectedController = candidate;
                    Global.getLogger(SSMSControllerModPluginEx.class).log(Level.INFO, "Identified controller [" + con.getName() + "], mappings associated successfully!");
                    break;
                } else if(controllerToConnect != null) {
                    con.poll();
                    selectedController = new HandlerController(con, null);
                    Global.getLogger(SSMSControllerModPluginEx.class).log(Level.INFO, "Identified controller [" + con.getName() + "], no mappings loaded!!");
                    break;
                }
            }
        }
        if(selectedController == null) {
            for (int i = 0; i < Controllers.getControllerCount(); i++) {
                Controller con = Controllers.getController(i);
                if (con.getButtonCount() > 6 && con.getAxisCount() >= 2) {
                    selectedController = new HandlerController(con, null);
                    Global.getLogger(SSMSControllerModPluginEx.class).log(Level.INFO, "Identified controller [" + con.getName() + "], no mappings loaded!!");
                    break;
                }
            }
        }
        if ( selectedController == null ) {
            selectedController = new HandlerController();
            selectedController.poll();
        }
        setActiveController(selectedController); 
    }

    static int fixAxisIndex(int axisIdx, List<Pair<Integer, Integer>> realIndices) {
        if(axisIdx >= 0 && realIndices.size() > axisIdx && axisIdx != 0xFF) return realIndices.get(axisIdx).two;
        return axisIdx;
    }

    static void convertAxisInstanceToIdx(ControllerMapping conMap, Controller con) {
        if(con.getAxisCount() == 0) return;
        try {
            List<Pair<Integer, Integer>> instances = new ArrayList<>();
            var axes = JInputBridges.controller(con.getClass()).getAxes(con);
            for(int axisIdx = 0; axisIdx < axes.size(); axisIdx++) {
                var axis = axes.get(axisIdx);
                var obj = JInputBridges.axis(axis.getClass()).getObject(axis);
                instances.add(new Pair<>(JInputBridges.axisObject(obj.getClass()).getInstance(obj), axisIdx));
            }
            instances.sort(Comparator.comparingInt(o -> o.one));
            for(var axisMapping : conMap.getMappedAxes()) {
                var newMapping = fixAxisIndices(axisMapping, instances);
                conMap.mapAxis(newMapping);
            }
        } catch(Throwable ex) {
            Global.getLogger(SSMSControllerModPluginEx.class).error("Couldn't reflect instance ID of controller axes!");
        }
    }

    static ControllerMapping.AxisData fixAxisIndices(ControllerMapping.AxisData axisMapping, List<Pair<Integer, Integer>> instances) {
         return new ControllerMapping.AxisData(axisMapping.getAxisMapping(),
                 axisMapping.getAxisId(),
                 fixAxisIndex(axisMapping.getAxisIndex(), instances));
    }

    //implementation of SDL_Swap16LE
    static String asLittleEndian(int i) {
         return String.format("%02x%02x", i & 0xFF, (i >> 8) & 0xFF);
    }

    // a rough approximation of SDL's SDL_CreateJoystickGUID to use their controller mapping JSON
    static String makeControllerGuid(int vendor, int product, int version) {
        String guid = "0300" + // first 2 bytes is always 0300 for USB
            "0000" + // CRC of the vendor name and device name?? seems to be always zero
            asLittleEndian(vendor) +
            "0000" + // always zero
            asLittleEndian(product) +
            "0000" + // always zero
            asLittleEndian(version) +
            "00" + // driver signature, always zero??
            "00"; // driver data, always zero??
        return guid;
    }

    static String getControllerGuid(Controller con) {
        String platform = System.getProperty("os.name");
        try {
            if(platform.contains("Windows")) {
                if (!NativeLibraryLoader.isLoaded() || NativeLibraryLoader.hasLoadError()) {
                    return null;
                }
                var privateDev = JInputBridges.controller(con.getClass()).getTarget(con);
                var device = JInputBridges.directInputTarget(privateDev.getClass()).getDevice(privateDev);
                var address = JInputBridges.directInputDevice(device.getClass()).getAddress(device);
                var vidpid = DirectInputDeviceEx.GetVidPid(address);
                if(vidpid != 0) {
                    return makeControllerGuid((int)(vidpid & 0xFFFF), (int)((vidpid >> 16) & 0xFFFF), 0);
                }
            } else if(platform.contains("Mac OS X")) {
                return null;
            } else if(platform.contains("Linux")) {
                var target = JInputBridges.controller(con.getClass()).getTarget(con);
                var eventController = JInputBridges.linuxTarget(target.getClass()).getEventController(target);
                var device = JInputBridges.linuxEventController(eventController.getClass()).getDevice(eventController);
                var inputDeviceId = JInputBridges.linuxDevice(device.getClass()).getInputId(device);
                var idBridge = JInputBridges.linuxInputId(inputDeviceId.getClass());
                int vendor = idBridge.getVendor(inputDeviceId);
                int product = idBridge.getProduct(inputDeviceId);
                int version = idBridge.getVersion(inputDeviceId);
                return makeControllerGuid(vendor, product, version);
            }
        } catch(Throwable ex) {
            Global.getLogger(SSMSControllerModPluginEx.class).log(Level.FATAL, "Failed to reflect controller GUID! ", ex);
        }
        return null;
    }

    static String getPlatformString() throws Exception {
        String platform = System.getProperty("os.name");
        if(platform.contains("Windows")) {
            return "Windows";
        } else if(platform.contains("Mac OS X")) {
            return "Mac OS X";
        } else if(platform.contains("Linux")) {
            return "Linux";
        }
        Global.getLogger(SSMSControllerModPluginEx.class).error("Unknown platform \"" + platform + "\"");
        throw new Exception("Unknown platform \"" + platform + "\"");
    }
}
