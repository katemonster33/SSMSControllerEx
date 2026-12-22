package ssms.controller.reflection.compiler;

import com.fs.graphics.util.Fader;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoTransferHandlerAPI;
import com.fs.starfarer.api.campaign.CoreUIAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.OptionPanelAPI;
import com.fs.starfarer.api.combat.CombatEntityAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipEngineControllerAPI;
import com.fs.starfarer.api.combat.ShipwideAIFlags;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.impl.combat.MineStrikeStats;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.ScrollPanelAPI;
import com.fs.starfarer.api.ui.UIComponentAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.campaign.CampaignState;
import com.fs.starfarer.campaign.comms.v2.EventsPanel;
import com.fs.starfarer.campaign.fleet.CampaignFleet;
import com.fs.starfarer.campaign.fleet.CargoData;
import com.fs.starfarer.campaign.fleet.FleetMember;
import com.fs.starfarer.campaign.save.LoadGameDialog;
import com.fs.starfarer.campaign.ui.UITable;
import com.fs.starfarer.campaign.ui.intel.FactionIntelPanel;
import com.fs.starfarer.campaign.ui.trade.CargoDataGridView;
import com.fs.starfarer.campaign.ui.trade.CargoItemStack;
import com.fs.starfarer.campaign.ui.trade.CargoStackView;
import com.fs.starfarer.combat.CombatState;
import com.fs.starfarer.coreui.AptitudeRow;
import com.fs.starfarer.coreui.refit.ModPickerDialogV3;
import com.fs.starfarer.coreui.refit.wgd2.WeaponGroupDialogV2;
import com.fs.starfarer.title.TitleScreenState;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.InputImplementation;
import org.lwjgl.util.vector.Vector2f;
import ssms.controller.reflection.ClassReflector;
import ssms.controller.reflection.FieldReflector;
import ssms.controller.reflection.MethodReflector;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.net.JarURLConnection;
import java.util.*;

/**
 * Central hub of runtime-compiled Starsector bridges.
 *
 * <p>Initialized once on first load via {@link #init(List)} in {@code onApplicationLoad()}.
 * Every internal Starsector class, obfuscated method, and private field used by the mod is
 * discovered eagerly and compiled into real JVM {@code .class} bytecode loaded with
 * {@link MethodHandles.Lookup#defineClass(byte[])}.</p>
 *
 * <p>After initialization:
 * <ul>
 *   <li>All public Starsector calls execute via direct JVM instructions ({@code invokevirtual},
 *       {@code invokeinterface}, {@code invokestatic}, {@code new}/{@code invokespecial},
 *       {@code getstatic}/{@code putstatic}) — zero reflection remains.</li>
 *   <li>All private/protected fields and methods execute via {@code private static final MethodHandle}
 *       with exact unboxed {@code invokeExact} signatures.</li>
 *   <li>If a future Starsector update breaks any reference, compilation fails eagerly at startup
 *       with a complete diagnostic report instead of crashing mid-gameplay.</li>
 * </ul>
 * </p>
 */
public final class StarsectorBridges {

    private static volatile StarsectorBridges INSTANCE;

    // ==================== Bridge Interfaces ====================

    public interface CombatStateBridge {
        void showWarroom(Object cs);
        void hideWarroom(Object cs);
        boolean isAutopilotOn(Object cs);
        void setAutopilot(Object cs, boolean value);
        UIPanelAPI getWidgetPanel(Object cs);
        float getZoomFactor(Object cs);
        void setVideoFeedSource(Object cs, ShipAPI target);
        void setAutoOmniShield(boolean value);
        boolean getAutoOmniShield();
        ShipwideAIFlags getPlayerShipShieldAIFlags(Object cs);
        Object getZoomTracker(Object cs);
        UIPanelAPI getWarroom(Object cs);
        UIPanelAPI getDeploymentDialog(Object cs);
        void setEntityToFollow(Object cs, Object target);
        UIPanelAPI getRibbon(Object cs);
        UIPanelAPI getOverlayPanelForCodex(Object cs);
    }

    public interface ZoomTrackerBridge {
        float getZoomA(Object zoomTracker);
        void setZoomA(Object zoomTracker, float value);
        void setZoomB(Object zoomTracker, float value);
        void setZoomMin(Object zoomTracker, float value);
        void setZoomMax(Object zoomTracker, float value);
    }

    public interface CampaignStateBridge {
        UIPanelAPI getScreenPanel(Object campaignState);
        float getZoomFactor(Object campaignState);
        CoreUIAPI getCoreUI(Object campaignState);
        UIPanelAPI getOverlayPanelForCodex(Object campaignState);
    }

    public interface CoreUIBridge {
        UIPanelAPI getLogistics(CoreUIAPI coreUi);
        UIPanelAPI getCourse(CoreUIAPI coreUi);
        UIPanelAPI getCurrentTab(CoreUIAPI coreUi);
        UIPanelAPI getAbilityBar(CoreUIAPI coreUi);
    }

    public interface CoursePanelBridge {
        Fader getInner(UIPanelAPI coursePanel);
    }

    public interface TitleScreenStateBridge {
        UIPanelAPI getScreenPanel(Object titleScreenState);
        Object getDialogType(Object titleScreenState);
        UIPanelAPI getMissionWidget(Object titleScreenState);
        UIPanelAPI getOverlayPanelForCodex(Object titleScreenState);
        UIPanelAPI getMainMenu(UIPanelAPI titleWidget);
        Object getMainMenuMode(UIPanelAPI mainMenu);
    }

    public interface MissionWidgetBridge {
        UIPanelAPI getMissionDetail(UIPanelAPI missionWidget);
        UIPanelAPI getMissionList(UIPanelAPI missionWidget);
        List<?> getMissionListItems(UIPanelAPI missionList);
        boolean isMissionItemSelected(Object missionItem);
    }

    public interface UIPanelBridge {
        List<?> getChildrenCopy(UIPanelAPI panel);
        Fader getFader(UIComponentAPI component);
        UIPanelAPI getParent(UIComponentAPI component);
    }

    public interface DialogBridge {
        UIPanelAPI getInnerPanel(UIPanelAPI msgBox);
        Map<?, ?> getOptionMap(UIPanelAPI msgBox);
        void actionPerformed(UIPanelAPI msgBox, Object arg1, Object arg2);
        boolean isBeingDismissed(UIPanelAPI dialog);
        boolean getAbsorbOutsideEvents(UIPanelAPI dialog);
    }

    public interface ButtonBridge {
        Object getRendererCheckbox(ButtonAPI button);
        Object getRendererPanelRaw(ButtonAPI button);
        UIPanelAPI getRendererInnerPanel(Object rendererPanel);
    }

    public interface ScrollPanelBridge {
        void ensureVisible(ScrollPanelAPI scroller, UIComponentAPI component);
        void clampOffset(ScrollPanelAPI scroller);
        void scrollToY(ScrollPanelAPI scroller, float y);
        UIPanelAPI getContentContainer(ScrollPanelAPI scroller);
    }

    public interface UITableBridge {
        UIPanelAPI getList(UITable table);
        void ensureVisible(UIPanelAPI list, UIComponentAPI component);
        List<?> getItems(UIPanelAPI list);
        float getItemHeight(UIPanelAPI grid);
        float getItemWidth(UIPanelAPI grid);
        int getColumns(UIPanelAPI grid);
    }

    public interface MapBridge {
        UIPanelAPI getMap(UIPanelAPI mapTab);
        UIPanelAPI getScroller(UIPanelAPI mapTab);
    }

    public interface CargoDataGridViewBridge {
        Object getStackView(CargoDataGridView gridView);
        ScrollPanelAPI getScroller(CargoDataGridView gridView);
    }

    public interface CargoTransferHandlerBridge {
        CargoItemStack getPickedUpStack(CargoTransferHandlerAPI handler);
        UIPanelAPI getOrigStackSource(CargoTransferHandlerAPI handler);
        UIPanelAPI getScrollbar(CargoTransferHandlerAPI handler);
        int getScrollbarValue(UIPanelAPI scrollbar);
        CargoDataGridView getCargoDataView(Object cargoSource);
    }

    public interface TradeUiBridge {
        void confirmTransaction(UIPanelAPI tradePanel);
        void cancelTransaction(UIPanelAPI tradePanel);
        UIPanelAPI getEntityCargoDisplay(UIPanelAPI tradePanel);
        UIPanelAPI getPlayerCargoDisplay(UIPanelAPI tradePanel);
        CargoTransferHandlerAPI getTransferHandler(UIPanelAPI tradePanel);
        CargoDataGridView getCargoDataView(UIPanelAPI cargoDisplay);
    }

    public interface InteractionDialogBridge {
        CoreUIAPI getCoreUI(InteractionDialogAPI dialog);
    }

    public interface OptionPanelBridge {
        void actionPerformed(UIPanelAPI optionPanel, Object arg1, Object arg2);
    }

    public interface BorderedPanelBridge {
        UIPanelAPI getPanel(UIPanelAPI borderedPanel);
        void setPanel(UIPanelAPI borderedPanel, UIPanelAPI inner);
        void setBorderInsetLeft(UIPanelAPI borderedPanel, float v);
        void setBorderInsetRight(UIPanelAPI borderedPanel, float v);
        void setBorderInsetTop(UIPanelAPI borderedPanel, float v);
        void setBorderInsetBottom(UIPanelAPI borderedPanel, float v);
    }

    public interface CharacterSheetBridge {
        List<?> getAptitudeRows(UIPanelAPI characterSheet);
        Map<?, ?> getButtonsMap(Object aptitudeRow);
    }

    public interface IntelTabBridge {
        FactionIntelPanel getFactionPanel(UIPanelAPI intelTab);
        EventsPanel getEventsPanel(UIPanelAPI intelTab);
        UIPanelAPI getPlanetsPanel(UIPanelAPI intelTab);
    }

    public interface CoreUIHUDBridge {
        void forceSync(UIPanelAPI hudPanel);
    }

    public interface ComboBoxBridge {
        UIPanelAPI create(float width, String text, List<String> items);
        String getSelected(UIPanelAPI comboBox);
        void setSelected(UIPanelAPI comboBox, String item);
    }

    public interface CardinalSteerBridge {
        void steer(ShipAPI ship, float angle, float maxSpeed);
    }

    public interface ShipEngineControllerBridge {
        float getEffectiveStrafeAcceleration(ShipEngineControllerAPI controller);
    }

    public interface WeaponAimBridge {
        Object getAimTracker(WeaponAPI weapon);
        void setAimTarget(Object aimTracker, Vector2f targetLocation);
    }

    public interface EnsureVisibleBridge {
        void ensureVisible(UIPanelAPI scroller, UIComponentAPI target);
    }

    public interface MineStrikeBridge {
        Vector2f findClearLocation(MineStrikeStats stats, ShipAPI ship, Vector2f target);
    }

    public interface InputShimBridge {
        InputImplementation getMouseImplementation();
        void setMouseImplementation(InputImplementation impl);
        InputImplementation getKeyboardImplementation();
        void setKeyboardImplementation(InputImplementation impl);
    }

    // ==================== Compiled Bridge Instances ====================

    public final CombatStateBridge combatState;
    public final ZoomTrackerBridge zoomTracker;
    public final CampaignStateBridge campaignState;
    public final CoreUIBridge coreUI;
    public final CoursePanelBridge coursePanel;
    public final TitleScreenStateBridge titleScreenState;
    public final MissionWidgetBridge missionWidget;
    public final UIPanelBridge uiPanel;
    public final DialogBridge dialog;
    public final ButtonBridge button;
    public final ScrollPanelBridge scrollPanel;
    public final UITableBridge uiTable;
    public final MapBridge map;
    public final CargoDataGridViewBridge cargoDataGridView;
    public final CargoTransferHandlerBridge cargoTransferHandler;
    public final TradeUiBridge tradeUi;
    public final InteractionDialogBridge interactionDialog;
    public final OptionPanelBridge optionPanel;
    public final BorderedPanelBridge borderedPanel;
    public final CharacterSheetBridge characterSheet;
    public final IntelTabBridge intelTab;
    public final CoreUIHUDBridge coreUIHUD;
    public final ComboBoxBridge comboBox;
    public final CardinalSteerBridge cardinalSteer;
    public final ShipEngineControllerBridge shipEngineController;
    public final WeaponAimBridge weaponAim;
    public final MineStrikeBridge mineStrike;
    public final InputShimBridge inputShim;

    private final Map<Class<?>, EnsureVisibleBridge> ensureVisibleByClass;

    // ==================== Discovered Class Tokens ====================

    public final Class<?> uiComponentCls;
    public final Class<?> uiPanelCls;
    public final Class<?> dialogBaseCls;
    public final Class<?> messageBoxCls;
    public final Class<?> coreUiCls;
    public final Class<?> coursePanelCls;
    public final Class<?> buttonCls;
    public final Class<?> mapTabCls;
    public final Class<?> mapComponentCls;
    public final Class<?> uiTableListCls;
    public final Class<?> weaponGroupRowCls;
    public final Class<?> fleetMemberViewCls;
    public final Class<?> tradeParentCls;
    public final Class<?> tradePanelCls;
    public final Class<?> borderedPanelCls;
    public final Class<?> characterSheetCls;
    public final Class<?> intelTabCls;
    public final Class<?> coreUiHudCls;
    public final Class<?> comboBoxCls;

    public final Map<String, BridgeCompiler.CompilationStats> stats;

    private StarsectorBridges(Builder b) {
        this.combatState = b.combatState;
        this.zoomTracker = b.zoomTracker;
        this.campaignState = b.campaignState;
        this.coreUI = b.coreUI;
        this.coursePanel = b.coursePanel;
        this.titleScreenState = b.titleScreenState;
        this.missionWidget = b.missionWidget;
        this.uiPanel = b.uiPanel;
        this.dialog = b.dialog;
        this.button = b.button;
        this.scrollPanel = b.scrollPanel;
        this.uiTable = b.uiTable;
        this.map = b.map;
        this.cargoDataGridView = b.cargoDataGridView;
        this.cargoTransferHandler = b.cargoTransferHandler;
        this.tradeUi = b.tradeUi;
        this.interactionDialog = b.interactionDialog;
        this.optionPanel = b.optionPanel;
        this.borderedPanel = b.borderedPanel;
        this.characterSheet = b.characterSheet;
        this.intelTab = b.intelTab;
        this.coreUIHUD = b.coreUIHUD;
        this.comboBox = b.comboBox;
        this.cardinalSteer = b.cardinalSteer;
        this.shipEngineController = b.shipEngineController;
        this.weaponAim = b.weaponAim;
        this.mineStrike = b.mineStrike;
        this.inputShim = b.inputShim;
        this.ensureVisibleByClass = b.ensureVisibleByClass;

        this.uiComponentCls = b.uiComponentCls;
        this.uiPanelCls = b.uiPanelCls;
        this.dialogBaseCls = b.dialogBaseCls;
        this.messageBoxCls = b.messageBoxCls;
        this.coreUiCls = b.coreUiCls;
        this.coursePanelCls = b.coursePanelCls;
        this.buttonCls = b.buttonCls;
        this.mapTabCls = b.mapTabCls;
        this.mapComponentCls = b.mapComponentCls;
        this.uiTableListCls = b.uiTableListCls;
        this.weaponGroupRowCls = b.weaponGroupRowCls;
        this.fleetMemberViewCls = b.fleetMemberViewCls;
        this.tradeParentCls = b.tradeParentCls;
        this.tradePanelCls = b.tradePanelCls;
        this.borderedPanelCls = b.borderedPanelCls;
        this.characterSheetCls = b.characterSheetCls;
        this.intelTabCls = b.intelTabCls;
        this.coreUiHudCls = b.coreUiHudCls;
        this.comboBoxCls = b.comboBoxCls;
        this.stats = Collections.unmodifiableMap(b.stats);
    }

    /**
     * Returns the eagerly-compiled singleton. If called before {@link #init(List)},
     * initializes automatically using {@link #discoverStarsectorClasses()}.
     */
    public static StarsectorBridges get() {
        StarsectorBridges inst = INSTANCE;
        if (inst == null) {
            synchronized (StarsectorBridges.class) {
                inst = INSTANCE;
                if (inst == null) {
                    try {
                        inst = compileAll(discoverStarsectorClasses());
                        INSTANCE = inst;
                    } catch (Exception ex) {
                        throw new RuntimeException("Failed to compile Starsector reflection bridges!", ex);
                    }
                }
            }
        }
        return inst;
    }

    /**
     * Eagerly compiles and verifies all bridges once at mod startup.
     */
    public static StarsectorBridges init(List<String> allStarsectorClassNames) throws Exception {
        synchronized (StarsectorBridges.class) {
            if (INSTANCE == null) {
                long t0 = System.nanoTime();
                INSTANCE = compileAll(allStarsectorClassNames);
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                int totalDirect = 0, totalHandles = 0, totalBytes = 0;
                for (BridgeCompiler.CompilationStats s : INSTANCE.stats.values()) {
                    totalDirect += s.directBytecodeBindings;
                    totalHandles += s.staticFinalHandleBindings;
                    totalBytes += s.emittedClassBytes;
                }
                try {
                    Global.getLogger(StarsectorBridges.class).info(
                            "Compiled " + INSTANCE.stats.size() + " Starsector bridges in " + ms + " ms "
                                    + "(direct bytecode=" + totalDirect + ", static final handles=" + totalHandles
                                    + ", total emitted=" + totalBytes + " bytes)");
                } catch (Throwable ignored) {
                    // Logger may be unavailable in standalone unit tests
                }
            }
            return INSTANCE;
        }
    }

    /**
     * Invokes {@code ensureVisible(target)} on any Starsector scrollable UI panel
     * using its eagerly-compiled bridge.
     */
    public void ensureVisible(UIPanelAPI scroller, UIComponentAPI target) {
        if (scroller == null || target == null) return;
        for (Class<?> cur = scroller.getClass(); cur != null; cur = cur.getSuperclass()) {
            EnsureVisibleBridge bridge = ensureVisibleByClass.get(cur);
            if (bridge != null) {
                bridge.ensureVisible(scroller, target);
                return;
            }
        }
        throw new IllegalStateException("No compiled EnsureVisibleBridge for scroller type: " + scroller.getClass().getName());
    }

    public static List<String> discoverStarsectorClasses() throws IOException {
        List<String> allClasses = new ArrayList<>();
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        var resources = classLoader.getResources("com/fs/starfarer/ui");
        while (resources.hasMoreElements()) {
            var resource = resources.nextElement();
            if ("jar".equals(resource.getProtocol())) {
                var jarConnection = (JarURLConnection) resource.openConnection();
                var jarFile = jarConnection.getJarFile();
                var entries = jarFile.entries();
                while (entries.hasMoreElements()) {
                    var entryName = entries.nextElement().getName();
                    if (entryName.endsWith(".class")) {
                        allClasses.add(entryName.replace('/', '.').substring(0, entryName.length() - 6));
                    }
                }
            }
        }
        return allClasses;
    }

    private static final class Builder {
        CombatStateBridge combatState;
        ZoomTrackerBridge zoomTracker;
        CampaignStateBridge campaignState;
        CoreUIBridge coreUI;
        CoursePanelBridge coursePanel;
        TitleScreenStateBridge titleScreenState;
        MissionWidgetBridge missionWidget;
        UIPanelBridge uiPanel;
        DialogBridge dialog;
        ButtonBridge button;
        ScrollPanelBridge scrollPanel;
        UITableBridge uiTable;
        MapBridge map;
        CargoDataGridViewBridge cargoDataGridView;
        CargoTransferHandlerBridge cargoTransferHandler;
        TradeUiBridge tradeUi;
        InteractionDialogBridge interactionDialog;
        OptionPanelBridge optionPanel;
        BorderedPanelBridge borderedPanel;
        CharacterSheetBridge characterSheet;
        IntelTabBridge intelTab;
        CoreUIHUDBridge coreUIHUD;
        ComboBoxBridge comboBox;
        CardinalSteerBridge cardinalSteer;
        ShipEngineControllerBridge shipEngineController;
        WeaponAimBridge weaponAim;
        MineStrikeBridge mineStrike;
        InputShimBridge inputShim;
        Map<Class<?>, EnsureVisibleBridge> ensureVisibleByClass = new HashMap<>();

        Class<?> uiComponentCls;
        Class<?> uiPanelCls;
        Class<?> dialogBaseCls;
        Class<?> messageBoxCls;
        Class<?> coreUiCls;
        Class<?> coursePanelCls;
        Class<?> buttonCls;
        Class<?> mapTabCls;
        Class<?> mapComponentCls;
        Class<?> uiTableListCls;
        Class<?> weaponGroupRowCls;
        Class<?> fleetMemberViewCls;
        Class<?> tradeParentCls;
        Class<?> tradePanelCls;
        Class<?> borderedPanelCls;
        Class<?> characterSheetCls;
        Class<?> intelTabCls;
        Class<?> coreUiHudCls;
        Class<?> comboBoxCls;

        Map<String, BridgeCompiler.CompilationStats> stats = new LinkedHashMap<>();
    }

    public static StarsectorBridges compileAll(List<String> allStarsectorClassNames) throws Exception {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        Builder b = new Builder();

        // ---- Phase 1: Single scan over Starsector classes for obfuscated types ----
        Class<?> comboCls = null;
        Class<?> steerCls = null;
        MethodReflector steerMethod = null;
        Class<?> fleetMemberViewCls = null;
        Class<?> buttonCls = null;
        Class<?> titleWidgetCls = null;
        Class<?> missionItemCls = null;
        Class<?> tradeParentCls = null;
        Class<?> tradePanelCls = null;
        Class<?> interactionDialogCls = null;
        Class<?> optionPanelCls = null;
        Class<?> borderedPanelCls = null;
        Class<?> characterSheetCls = null;
        Class<?> intelTabCls = null;
        Class<?> shipEngineControllerCls = null;
        Class<?> weaponInternalIface = null;
        List<Class<?>> ensureVisibleClasses = new ArrayList<>();

        boolean prevSuppress = ClassReflector.suppressWarnings;
        ClassReflector.suppressWarnings = true;
        try {
            for (String clsName : allStarsectorClassNames) {
                if (clsName.startsWith("com.fs.starfarer.ui")) {
                    try {
                        Class<?> c = Class.forName(clsName, false, cl);
                        ClassReflector cr = new ClassReflector(c);
                        if (comboCls == null && UIPanelAPI.class.isAssignableFrom(c)
                                && cr.getDeclaredConstructor(float.class, String.class, List.class) != null
                                && cr.getDeclaredMethod("getSelected") != null
                                && cr.getDeclaredMethod("setSelected", String.class) != null) {
                            comboCls = c;
                        }
                        if (buttonCls == null && ButtonAPI.class.isAssignableFrom(c) && !c.isInterface()
                                && cr.getDeclaredMethod("getRendererCheckbox") != null
                                && cr.getDeclaredMethod("getRendererPanel") != null) {
                            buttonCls = c;
                        }
                        if (borderedPanelCls == null && UIPanelAPI.class.isAssignableFrom(c)
                                && cr.getDeclaredMethod("setBorderInsetLeft", float.class) != null
                                && cr.getDeclaredMethod("getPanel") != null) {
                            borderedPanelCls = c;
                        }
                        if (interactionDialogCls == null && InteractionDialogAPI.class.isAssignableFrom(c) && !c.isInterface()
                                && cr.getDeclaredMethod("getCoreUI") != null) {
                            interactionDialogCls = c;
                        }
                        if (optionPanelCls == null && OptionPanelAPI.class.isAssignableFrom(c) && !c.isInterface()
                                && cr.getDeclaredMethod("actionPerformed", Object.class, Object.class) != null) {
                            optionPanelCls = c;
                        }
                        if (hasSingleArgEnsureVisible(cr)) {
                            ensureVisibleClasses.add(c);
                        }
                    } catch (Throwable ignored) {}
                } else if (clsName.startsWith("com.fs.starfarer.coreui")) {
                    try {
                        Class<?> c = Class.forName(clsName, false, cl);
                        ClassReflector cr = new ClassReflector(c);
                        int depth = clsName.split("\\.").length;
                        if (fleetMemberViewCls == null && depth == 5
                                && cr.getDeclaredMethod("showScuttleDialog", FleetMember.class) != null
                                && cr.getDeclaredMethod("showCaptainPickerDialog", FleetMember.class) != null
                                && cr.getDeclaredMethod("showBuyConfirmDialog", FleetMember.class) != null
                                && cr.getDeclaredMethod("showSellConfirmDialog", FleetMember.class) != null) {
                            fleetMemberViewCls = c;
                        }
                        if (characterSheetCls == null && UIPanelAPI.class.isAssignableFrom(c)
                                && cr.getDeclaredMethod("getAptitudeRows") != null) {
                            characterSheetCls = c;
                        }
                        if (tradeParentCls == null && UIPanelAPI.class.isAssignableFrom(c)
                                && cr.getDeclaredMethod("shouldShowLogisticsOnSwitch") != null
                                && cr.getDeclaredMethod("getTradePanel") != null) {
                            tradeParentCls = c;
                            tradePanelCls = cr.getDeclaredMethod("getTradePanel").getReturnType();
                        }
                        if (hasSingleArgEnsureVisible(cr)) {
                            ensureVisibleClasses.add(c);
                        }
                    } catch (Throwable ignored) {}
                } else if (clsName.startsWith("com.fs.starfarer.campaign.comms")) {
                    try {
                        Class<?> c = Class.forName(clsName, false, cl);
                        ClassReflector cr = new ClassReflector(c);
                        if (intelTabCls == null && UIPanelAPI.class.isAssignableFrom(c)
                                && cr.getDeclaredMethod("getFactionPanel") != null
                                && cr.getDeclaredMethod("getEventsPanel") != null
                                && cr.getDeclaredMethod("getPlanetsPanel") != null) {
                            intelTabCls = c;
                        }
                        if (hasSingleArgEnsureVisible(cr)) {
                            ensureVisibleClasses.add(c);
                        }
                    } catch (Throwable ignored) {}
                } else if (clsName.startsWith("com.fs.starfarer.title")) {
                    try {
                        Class<?> c = Class.forName(clsName, false, cl);
                        ClassReflector cr = new ClassReflector(c);
                        if (titleWidgetCls == null && UIPanelAPI.class.isAssignableFrom(c)
                                && cr.getDeclaredMethod("getMainMenu") != null) {
                            titleWidgetCls = c;
                        }
                        if (missionItemCls == null && UIPanelAPI.class.isAssignableFrom(c)
                                && cr.getDeclaredMethod("setSelected", boolean.class) != null
                                && cr.getDeclaredMethod("getSpec") != null) {
                            missionItemCls = c;
                        }
                    } catch (Throwable ignored) {}
                } else if (clsName.startsWith("com.fs.starfarer.combat")) {
                    try {
                        if (steerMethod == null && clsName.startsWith("com.fs.starfarer.combat.ai") && clsName.split("\\.").length == 6) {
                            Class<?> c = Class.forName(clsName, false, cl);
                            ClassReflector cr = new ClassReflector(c);
                            var ctors = cr.getDeclaredConstructors();
                            if (ctors.length == 1 && ctors[0].getParameterTypes().length == 0) {
                                for (MethodReflector m : cr.getDeclaredMethods()) {
                                    Class<?>[] p = m.getParameterTypes();
                                    if (p.length == 3
                                            && (m.getModifiers() & 0x0008) != 0
                                            && m.getReturnType() == void.class
                                            && CombatEntityAPI.class.isAssignableFrom(p[0])
                                            && p[1] == float.class
                                            && p[2] == float.class) {
                                        steerCls = c;
                                        steerMethod = m;
                                        break;
                                    }
                                }
                            }
                        } else if (shipEngineControllerCls == null && clsName.startsWith("com.fs.starfarer.combat.entities.ship")) {
                            Class<?> c = Class.forName(clsName, false, cl);
                            if (ShipEngineControllerAPI.class.isAssignableFrom(c) && !c.isInterface()) {
                                if (new ClassReflector(c).getDeclaredMethod("getEffectiveStrafeAcceleration") != null) {
                                    shipEngineControllerCls = c;
                                }
                            }
                        } else if (weaponInternalIface == null && clsName.startsWith("com.fs.starfarer.combat.systems")) {
                            Class<?> c = Class.forName(clsName, false, cl);
                            if (c.isInterface() && WeaponAPI.class.isAssignableFrom(c)
                                    && new ClassReflector(c).getDeclaredMethod("getAimTracker") != null) {
                                weaponInternalIface = c;
                            }
                        }
                    } catch (Throwable ignored) {}
                }
            }
        } finally {
            ClassReflector.suppressWarnings = prevSuppress;
        }

        // ---- Phase 2: Compile every bridge eagerly ----

        // 1. CombatStateBridge
        var csComp = BridgeCompiler.forInterface(CombatStateBridge.class)
                .bindMethod("showWarroom", CombatState.class, "showWarroom")
                .bindMethod("hideWarroom", CombatState.class, "hideWarroom")
                .bindMethod("isAutopilotOn", CombatState.class, "isAutopilotOn")
                .bindMethod("setAutopilot", CombatState.class, "setAutopilot", boolean.class)
                .bindMethod("getWidgetPanel", CombatState.class, "getWidgetPanel")
                .bindMethod("getZoomFactor", CombatState.class, "getZoomFactor")
                .bindMethod("setVideoFeedSource", CombatState.class, "setVideoFeedSource")
                .bindFieldSetter("setAutoOmniShield", CombatState.class, "AUTO_OMNI_SHIELDS")
                .bindFieldGetter("getAutoOmniShield", CombatState.class, "AUTO_OMNI_SHIELDS")
                .bindFieldGetter("getPlayerShipShieldAIFlags", CombatState.class, "playerShipShieldAIFlags")
                .bindFieldGetter("getZoomTracker", CombatState.class, "zoomTracker")
                .bindFieldGetter("getWarroom", CombatState.class, "warroom")
                .bindFieldGetter("getDeploymentDialog", CombatState.class, "fdd")
                .bindFieldSetter("setEntityToFollow", CombatState.class, "entityToFollow")
                .bindMethod("getRibbon", CombatState.class, "getRibbon")
                .bindMethod("getOverlayPanelForCodex", CombatState.class, "getOverlayPanelForCodex");
        b.combatState = csComp.compile(lookup);
        b.stats.put("CombatStateBridge", csComp.getLastStats());

        // 2. ZoomTrackerBridge
        Class<?> zoomTrackerCls = new ClassReflector(CombatState.class).getDeclaredField("zoomTracker").getType();
        String[] floatFields = new String[4];
        int fi = 0;
        for (FieldReflector f : new ClassReflector(zoomTrackerCls).getDeclaredFields()) {
            if (f.getType() == float.class) {
                floatFields[fi++] = f.getName();
                if (fi == 4) break;
            }
        }
        var ztComp = BridgeCompiler.forInterface(ZoomTrackerBridge.class)
                .bindFieldGetter("getZoomA", zoomTrackerCls, floatFields[0])
                .bindFieldSetter("setZoomA", zoomTrackerCls, floatFields[0])
                .bindFieldSetter("setZoomB", zoomTrackerCls, floatFields[1])
                .bindFieldSetter("setZoomMin", zoomTrackerCls, floatFields[2])
                .bindFieldSetter("setZoomMax", zoomTrackerCls, floatFields[3]);
        b.zoomTracker = ztComp.compile(lookup);
        b.stats.put("ZoomTrackerBridge", ztComp.getLastStats());

        // 3. CampaignStateBridge
        var campComp = BridgeCompiler.forInterface(CampaignStateBridge.class)
                .bindMethod("getScreenPanel", CampaignState.class, "getScreenPanel")
                .bindMethod("getZoomFactor", CampaignState.class, "getZoomFactor")
                .bindFieldGetter("getCoreUI", CampaignState.class, "core")
                .bindMethod("getOverlayPanelForCodex", CampaignState.class, "getOverlayPanelForCodex");
        b.campaignState = campComp.compile(lookup);
        b.stats.put("CampaignStateBridge", campComp.getLastStats());

        // 4. CoreUIBridge & CoursePanelBridge & CoreUIHUDBridge
        b.coreUiCls = new ClassReflector(CampaignState.class).getDeclaredField("core").getType();
        String abilityBarField = findAbilityBarField(b.coreUiCls);
        var coreComp = BridgeCompiler.forInterface(CoreUIBridge.class)
                .bindMethod("getLogistics", b.coreUiCls, "getLogistics")
                .bindMethod("getCourse", b.coreUiCls, "getCourse")
                .bindMethod("getCurrentTab", b.coreUiCls, "getCurrentTab")
                .bindFieldGetter("getAbilityBar", b.coreUiCls, abilityBarField);
        b.coreUI = coreComp.compile(lookup);
        b.stats.put("CoreUIBridge", coreComp.getLastStats());

        b.coursePanelCls = new ClassReflector(b.coreUiCls).getDeclaredMethod("getCourse").getReturnType();
        var courseComp = BridgeCompiler.forInterface(CoursePanelBridge.class)
                .bindMethod("getInner", b.coursePanelCls, "getInner");
        b.coursePanel = courseComp.compile(lookup);
        b.stats.put("CoursePanelBridge", courseComp.getLastStats());

        b.coreUiHudCls = new ClassReflector(b.coreUiCls).getDeclaredMethod("getLogistics").getReturnType();
        var hudComp = BridgeCompiler.forInterface(CoreUIHUDBridge.class)
                .bindMethod("forceSync", b.coreUiHudCls, "forceSync");
        b.coreUIHUD = hudComp.compile(lookup);
        b.stats.put("CoreUIHUDBridge", hudComp.getLastStats());

        // 5. TitleScreenStateBridge & MissionWidgetBridge
        Class<?> mainMenuCls = new ClassReflector(titleWidgetCls).getDeclaredMethod("getMainMenu").getReturnType();
        var tsComp = BridgeCompiler.forInterface(TitleScreenStateBridge.class)
                .bindMethod("getScreenPanel", TitleScreenState.class, "getScreenPanel")
                .bindFieldGetter("getDialogType", TitleScreenState.class, "dialogType")
                .bindFieldGetter("getMissionWidget", TitleScreenState.class, "missionWidget")
                .bindMethod("getOverlayPanelForCodex", TitleScreenState.class, "getOverlayPanelForCodex")
                .bindMethod("getMainMenu", titleWidgetCls, "getMainMenu")
                .bindMethod("getMainMenuMode", mainMenuCls, "getMode");
        b.titleScreenState = tsComp.compile(lookup);
        b.stats.put("TitleScreenStateBridge", tsComp.getLastStats());

        Class<?> missionWidgetCls = new ClassReflector(TitleScreenState.class).getDeclaredField("missionWidget").getType();
        Class<?> missionListCls = new ClassReflector(missionWidgetCls).getDeclaredMethod("getMissionList").getReturnType();
        String missionItemsField = null;
        for (FieldReflector f : new ClassReflector(missionListCls).getDeclaredFields()) {
            if (List.class.isAssignableFrom(f.getType())) {
                missionItemsField = f.getName();
            }
        }
        String missionSelectedField = BytecodeFieldFinder.findUniqueFieldWrittenBy(missionItemCls, "setSelected", "(Z)V");
        var mwComp = BridgeCompiler.forInterface(MissionWidgetBridge.class)
                .bindMethod("getMissionDetail", missionWidgetCls, "getMissionDetail")
                .bindMethod("getMissionList", missionWidgetCls, "getMissionList")
                .bindFieldGetter("getMissionListItems", missionListCls, missionItemsField)
                .bindFieldGetter("isMissionItemSelected", missionItemCls, missionSelectedField);
        b.missionWidget = mwComp.compile(lookup);
        b.stats.put("MissionWidgetBridge", mwComp.getLastStats());

        // 6. UIPanelBridge & DialogBridge
        b.messageBoxCls = LoadGameDialog.class.getSuperclass();
        b.dialogBaseCls = ModPickerDialogV3.class.getSuperclass();
        b.uiPanelCls = b.messageBoxCls.getSuperclass().getSuperclass();
        b.uiComponentCls = b.uiPanelCls.getSuperclass();
        if (!UIPanelAPI.class.isAssignableFrom(b.uiPanelCls)) {
            throw new IllegalStateException("Unexpected UIPanel class hierarchy: " + b.uiPanelCls.getName());
        }

        var uiComp = BridgeCompiler.forInterface(UIPanelBridge.class)
                .bindMethod("getChildrenCopy", b.uiPanelCls, "getChildrenCopy")
                .bindMethod("getFader", b.uiComponentCls, "getFader")
                .bindMethod("getParent", b.uiComponentCls, "getParent");
        b.uiPanel = uiComp.compile(lookup);
        b.stats.put("UIPanelBridge", uiComp.getLastStats());

        String absorbFieldName = BytecodeFieldFinder.findUniqueFieldWrittenBy(b.dialogBaseCls, "setAbsorbOutsideEvents", "(Z)V");
        var dlgComp = BridgeCompiler.forInterface(DialogBridge.class)
                .bindMethod("getInnerPanel", b.messageBoxCls, "getInnerPanel")
                .bindMethod("getOptionMap", b.messageBoxCls, "getOptionMap")
                .bindMethod("actionPerformed", b.messageBoxCls, "actionPerformed", Object.class, Object.class)
                .bindMethod("isBeingDismissed", b.dialogBaseCls, "isBeingDismissed")
                .bindFieldGetter("getAbsorbOutsideEvents", b.dialogBaseCls, absorbFieldName);
        b.dialog = dlgComp.compile(lookup);
        b.stats.put("DialogBridge", dlgComp.getLastStats());

        // 7. ButtonBridge
        b.buttonCls = buttonCls;
        Class<?> rendererPanelCls = new ClassReflector(buttonCls).getDeclaredMethod("getRendererPanel").getReturnType();
        String rendererInnerField = BytecodeFieldFinder.findUniqueFieldWrittenBy(rendererPanelCls, "<init>", null);
        var btnComp = BridgeCompiler.forInterface(ButtonBridge.class)
                .bindMethod("getRendererCheckbox", buttonCls, "getRendererCheckbox")
                .bindMethod("getRendererPanelRaw", buttonCls, "getRendererPanel")
                .bindFieldGetter("getRendererInnerPanel", rendererPanelCls, rendererInnerField);
        b.button = btnComp.compile(lookup);
        b.stats.put("ButtonBridge", btnComp.getLastStats());

        // 8. ScrollPanelBridge & CargoDataGridViewBridge
        Class<?> scrollPanelCls = new ClassReflector(CargoDataGridView.class).getDeclaredField("scroller").getType();
        var spComp = BridgeCompiler.forInterface(ScrollPanelBridge.class)
                .bindMethod("ensureVisible", scrollPanelCls, "ensureVisible")
                .bindMethod("clampOffset", scrollPanelCls, "clampOffset")
                .bindMethod("scrollToY", scrollPanelCls, "scrollToY", float.class)
                .bindMethod("getContentContainer", scrollPanelCls, "getContentContainer");
        b.scrollPanel = spComp.compile(lookup);
        b.stats.put("ScrollPanelBridge", spComp.getLastStats());

        var cdgvComp = BridgeCompiler.forInterface(CargoDataGridViewBridge.class)
                .bindFieldGetter("getStackView", CargoDataGridView.class, "stackView")
                .bindFieldGetter("getScroller", CargoDataGridView.class, "scroller");
        b.cargoDataGridView = cdgvComp.compile(lookup);
        b.stats.put("CargoDataGridViewBridge", cdgvComp.getLastStats());

        // 9. UITableBridge (also covers FleetTabReflector grid methods on com.fs.starfarer.coreui.x!)
        b.uiTableListCls = new ClassReflector(UITable.class).getDeclaredMethod("getList").getReturnType();
        var uitComp = BridgeCompiler.forInterface(UITableBridge.class)
                .bindMethod("getList", UITable.class, "getList")
                .bindMethod("ensureVisible", b.uiTableListCls, "ensureVisible")
                .bindMethod("getItems", b.uiTableListCls, "getItems")
                .bindMethod("getItemHeight", b.uiTableListCls, "getItemHeight")
                .bindMethod("getItemWidth", b.uiTableListCls, "getItemWidth")
                .bindMethod("getColumns", b.uiTableListCls, "getColumns");
        b.uiTable = uitComp.compile(lookup);
        b.stats.put("UITableBridge", uitComp.getLastStats());

        // 10. MapBridge
        b.mapTabCls = new ClassReflector(EventsPanel.class).getDeclaredMethod("getMap").getReturnType();
        b.mapComponentCls = new ClassReflector(b.mapTabCls).getDeclaredMethod("getMap").getReturnType();
        var mapComp = BridgeCompiler.forInterface(MapBridge.class)
                .bindMethod("getMap", b.mapTabCls, "getMap")
                .bindMethod("getScroller", b.mapTabCls, "getScroller");
        b.map = mapComp.compile(lookup);
        b.stats.put("MapBridge", mapComp.getLastStats());

        // 11. TradeUiBridge & CargoTransferHandlerBridge
        b.tradeParentCls = tradeParentCls;
        b.tradePanelCls = tradePanelCls;
        Class<?> cargoDisplayCls = new ClassReflector(tradePanelCls).getDeclaredMethod("getEntityCargoDisplay").getReturnType();
        var tradeComp = BridgeCompiler.forInterface(TradeUiBridge.class)
                .bindMethod("confirmTransaction", tradePanelCls, "confirmTransaction")
                .bindMethod("cancelTransaction", tradePanelCls, "cancelTransaction")
                .bindMethod("getEntityCargoDisplay", tradePanelCls, "getEntityCargoDisplay")
                .bindMethod("getPlayerCargoDisplay", tradePanelCls, "getPlayerCargoDisplay")
                .bindMethod("getTransferHandler", tradePanelCls, "getTransferHandler")
                .bindMethod("getCargoDataView", cargoDisplayCls, "getCargoDataView");
        b.tradeUi = tradeComp.compile(lookup);
        b.stats.put("TradeUiBridge", tradeComp.getLastStats());

        Class<?> cthCls = new ClassReflector(tradePanelCls).getDeclaredMethod("getTransferHandler").getReturnType();
        Class<?> cargoSourceIface = new ClassReflector(cthCls).getDeclaredMethod("getOrigStackSource").getReturnType();
        String scrollbarFieldName = null;
        Class<?> scrollbarCls = null;
        for (FieldReflector f : new ClassReflector(cthCls).getDeclaredFields()) {
            Class<?> ft = f.getType();
            if (UIPanelAPI.class.isAssignableFrom(ft)
                    && !CargoItemStack.class.isAssignableFrom(ft)
                    && !CargoStackView.class.isAssignableFrom(ft)
                    && !CargoData.class.isAssignableFrom(ft)) {
                scrollbarFieldName = f.getName();
                scrollbarCls = ft;
                break;
            }
        }
        var cthComp = BridgeCompiler.forInterface(CargoTransferHandlerBridge.class)
                .bindMethod("getPickedUpStack", cthCls, "getPickedUpStack")
                .bindMethod("getOrigStackSource", cthCls, "getOrigStackSource")
                .bindFieldGetter("getScrollbar", cthCls, scrollbarFieldName)
                .bindMethod("getScrollbarValue", scrollbarCls, "getValue")
                .bindMethod("getCargoDataView", cargoSourceIface, "getCargoDataView");
        b.cargoTransferHandler = cthComp.compile(lookup);
        b.stats.put("CargoTransferHandlerBridge", cthComp.getLastStats());

        // 12. InteractionDialogBridge & OptionPanelBridge
        var idComp = BridgeCompiler.forInterface(InteractionDialogBridge.class)
                .bindMethod("getCoreUI", interactionDialogCls, "getCoreUI");
        b.interactionDialog = idComp.compile(lookup);
        b.stats.put("InteractionDialogBridge", idComp.getLastStats());

        var opComp = BridgeCompiler.forInterface(OptionPanelBridge.class)
                .bindMethod("actionPerformed", optionPanelCls, "actionPerformed", Object.class, Object.class);
        b.optionPanel = opComp.compile(lookup);
        b.stats.put("OptionPanelBridge", opComp.getLastStats());

        // 13. BorderedPanelBridge, CharacterSheetBridge, IntelTabBridge
        b.borderedPanelCls = borderedPanelCls;
        var bpComp = BridgeCompiler.forInterface(BorderedPanelBridge.class)
                .bindMethod("getPanel", borderedPanelCls, "getPanel")
                .bindMethod("setPanel", borderedPanelCls, "setPanel")
                .bindMethod("setBorderInsetLeft", borderedPanelCls, "setBorderInsetLeft", float.class)
                .bindMethod("setBorderInsetRight", borderedPanelCls, "setBorderInsetRight", float.class)
                .bindMethod("setBorderInsetTop", borderedPanelCls, "setBorderInsetTop", float.class)
                .bindMethod("setBorderInsetBottom", borderedPanelCls, "setBorderInsetBottom", float.class);
        b.borderedPanel = bpComp.compile(lookup);
        b.stats.put("BorderedPanelBridge", bpComp.getLastStats());

        b.characterSheetCls = characterSheetCls;
        var charComp = BridgeCompiler.forInterface(CharacterSheetBridge.class)
                .bindMethod("getAptitudeRows", characterSheetCls, "getAptitudeRows")
                .bindMethod("getButtonsMap", AptitudeRow.class, "getButtonsMap");
        b.characterSheet = charComp.compile(lookup);
        b.stats.put("CharacterSheetBridge", charComp.getLastStats());

        b.intelTabCls = intelTabCls;
        var intelComp = BridgeCompiler.forInterface(IntelTabBridge.class)
                .bindMethod("getFactionPanel", intelTabCls, "getFactionPanel")
                .bindMethod("getEventsPanel", intelTabCls, "getEventsPanel")
                .bindMethod("getPlanetsPanel", intelTabCls, "getPlanetsPanel");
        b.intelTab = intelComp.compile(lookup);
        b.stats.put("IntelTabBridge", intelComp.getLastStats());

        // 14. ComboBoxBridge, CardinalSteerBridge, ShipEngineControllerBridge, WeaponAimBridge
        b.comboBoxCls = comboCls;
        var comboComp = BridgeCompiler.forInterface(ComboBoxBridge.class)
                .bindConstructor("create", comboCls, float.class, String.class, List.class)
                .bindMethod("getSelected", comboCls, "getSelected")
                .bindMethod("setSelected", comboCls, "setSelected", String.class);
        b.comboBox = comboComp.compile(lookup);
        b.stats.put("ComboBoxBridge", comboComp.getLastStats());

        var steerComp = BridgeCompiler.forInterface(CardinalSteerBridge.class)
                .bindStaticMethod("steer", steerCls, steerMethod);
        b.cardinalSteer = steerComp.compile(lookup);
        b.stats.put("CardinalSteerBridge", steerComp.getLastStats());

        var secComp = BridgeCompiler.forInterface(ShipEngineControllerBridge.class)
                .bindMethod("getEffectiveStrafeAcceleration", shipEngineControllerCls, "getEffectiveStrafeAcceleration");
        b.shipEngineController = secComp.compile(lookup);
        b.stats.put("ShipEngineControllerBridge", secComp.getLastStats());

        Class<?> aimTrackerCls = new ClassReflector(weaponInternalIface).getDeclaredMethod("getAimTracker").getReturnType();
        MethodReflector setAimMethod = null;
        for (MethodReflector m : new ClassReflector(aimTrackerCls).getDeclaredMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 1 && p[0] == Vector2f.class && m.getReturnType() == void.class) {
                setAimMethod = m;
                break;
            }
        }
        var weaponComp = BridgeCompiler.forInterface(WeaponAimBridge.class)
                .bindMethod("getAimTracker", weaponInternalIface, "getAimTracker")
                .bindInstanceMethod("setAimTarget", aimTrackerCls, setAimMethod);
        b.weaponAim = weaponComp.compile(lookup);
        b.stats.put("WeaponAimBridge", weaponComp.getLastStats());

        // 15. EnsureVisibleBridges (for NewGameUI portrait scroller and any other scrollable panel)
        for (Class<?> evCls : ensureVisibleClasses) {
            var evComp = BridgeCompiler.forInterface(EnsureVisibleBridge.class)
                    .bindMethod("ensureVisible", evCls, "ensureVisible");
            b.ensureVisibleByClass.put(evCls, evComp.compile(lookup));
            b.stats.put("EnsureVisibleBridge(" + evCls.getSimpleName() + ")", evComp.getLastStats());
        }

        // 16. MineStrikeBridge & InputShimBridge
        var mineComp = BridgeCompiler.forInterface(MineStrikeBridge.class)
                .bindMethod("findClearLocation", MineStrikeStats.class, "findClearLocation", ShipAPI.class, Vector2f.class);
        b.mineStrike = mineComp.compile(lookup);
        b.stats.put("MineStrikeBridge", mineComp.getLastStats());

        var shimComp = BridgeCompiler.forInterface(InputShimBridge.class)
                .bindFieldGetter("getMouseImplementation", Mouse.class, "implementation")
                .bindFieldSetter("setMouseImplementation", Mouse.class, "implementation")
                .bindFieldGetter("getKeyboardImplementation", Keyboard.class, "implementation")
                .bindFieldSetter("setKeyboardImplementation", Keyboard.class, "implementation");
        b.inputShim = shimComp.compile(lookup);
        b.stats.put("InputShimBridge", shimComp.getLastStats());

        // 17. Discovered class tokens
        var trs = new ClassReflector(WeaponGroupDialogV2.class).findDeclaredMethod("tableRowSelected");
        b.weaponGroupRowCls = trs.getParameterTypes()[1];
        b.fleetMemberViewCls = fleetMemberViewCls;

        return new StarsectorBridges(b);
    }

    private static boolean hasSingleArgEnsureVisible(ClassReflector cr) {
        for (MethodReflector m : cr.getDeclaredMethods()) {
            if ("ensureVisible".equals(m.getName()) && m.getParameterTypes().length == 1) {
                return true;
            }
        }
        return false;
    }

    private static String findAbilityBarField(Class<?> coreUiCls) throws Exception {
        Class<?> terrainCls = new ClassReflector(coreUiCls).getDeclaredMethod("getTerrainInfo").getReturnType();
        String terrainDesc = BridgeClassEmitter.descriptor(terrainCls);
        String ownerInternal = BridgeClassEmitter.internalName(coreUiCls);
        for (BytecodeFieldFinder.FieldRef ref : BytecodeFieldFinder.findFieldRefsInMethod(coreUiCls, "showAbilityBar", "()V")) {
            if (ref.opcode == 0xb4 && ref.ownerInternalName.equals(ownerInternal) && !ref.fieldDescriptor.equals(terrainDesc)) {
                return ref.fieldName;
            }
        }
        boolean prev = ClassReflector.suppressWarnings;
        ClassReflector.suppressWarnings = true;
        try {
            int matches = 0;
            for (FieldReflector f : new ClassReflector(coreUiCls).getDeclaredFields()) {
                if (UIPanelAPI.class.isAssignableFrom(f.getType())
                        && new ClassReflector(f.getType()).getDeclaredConstructor(CampaignFleet.class) != null
                        && (++matches) == 2) {
                    return f.getName();
                }
            }
        } finally {
            ClassReflector.suppressWarnings = prev;
        }
        throw new IllegalStateException("Could not find abilityBar field on " + coreUiCls.getName());
    }
}
