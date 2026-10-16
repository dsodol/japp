package com.sodol.japp.core;

import com.sodol.infra.AppLogger;
import com.sodol.infra.ErrorCollector;
import com.sodol.infra.UIAppender;
import com.sodol.japp.core.cfg.*;
import com.sodol.japp.core.layouts.*;
import com.sodol.japp.debug_api.DebugApiServer;
import com.sodol.japp.debug_api.DebugCursor;
import com.sodol.japp.debug_api.DebugCursorImage;
import com.sodol.japp.subapps.default_subapp.DefaultSubapp;
import com.sodol.japp.ui.options.ModulesTabProducer;
import com.sodol.japp.ui.options.OptionsDlg;
import com.sodol.japp.ui.options.SubappsTabProducer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.events.ShellEvent;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

public class BaseApp extends BaseApp_GUI_Foundation implements DS_SingleRowCfg, App {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String DEFAULT_SUBAPP_CLASS = "com.sodol.japp.subapps.default_subapp.DefaultSubapp";

    @DS_ORM
    @DS_No_UI_Gen
    @DS_ORM_POLY(args = {"contentArea"})
    protected DSLayout layout;

    private Combo layoutCombo;

    private DSPanel staging;

    protected List<String> subappClasses;

    // Direct Map instead of wrapper class
    protected Map<String, SubappInfoRowCfg> subappInfo = new LinkedHashMap<>();

    protected SubappsTabProducer subappsTabProducer;

    protected ModulesTabProducer modulesTabProducer;

    protected DefaultSubapp defaultSubapp;
    protected Map<String, Subapp> subapps = new LinkedHashMap<>();
    private Map<Subapp, MenuItem> subappMenuItems = new HashMap<>();

    // Currently active frame (null if none)
    //protected ContentFrame activeFrame = null;

    // Direct Map instead of wrapper class
    protected Map<FrameIdCfg, PinnedFrameRowCfg> pinnedFrames = new LinkedHashMap<>();

    // Error collector for UI alert system
    protected ErrorCollector errorCollector = new ErrorCollector();

    // Shared file path favorites (loaded on startup, saved on shutdown)
    protected FilePathFavoritesCfg filePathFavorites;

    public BaseApp() {
        super();

    }

    @Override
    public ErrorCollector getErrorCollector() {
        return errorCollector;
    }

    @Override
    public FilePathFavoritesCfg getFilePathFavorites() {
        return filePathFavorites;
    }

    private Path getFilePathFavoritesPath() {
        return Path.of(getPerMachineStoragePathDir()).resolve("file_path_favorites.json");
    }

    public void updateLayoutCombo() {
        LayoutName current = layout.getLayoutName();
        for (int i = 0; i < LayoutName.values().length; i++) {
            if (LayoutName.values()[i] == current) {
                layoutCombo.select(i);
                break;
            }
        }
    }

    // to be used in BaseApp subclasses
    protected boolean isSubappAlwaysEnabled(String className) {
        return false;
    }

    // to be used in BaseApp subclasses
    protected void initSubapp(Subapp subapp) {
        subapp.initSubapp();
    }

    protected void initSubapps() {
        // External modules first: their classes join discovery and the per-class logging levels.
        ModuleRegistry.load();
        appClasses.addAll(ModuleRegistry.getModuleClasses());
        appClasses.sort(String::compareTo);

        List<String> found = new ArrayList<>(appClasses.stream()
                .filter(s -> s.startsWith("com.sodol.japp.subapps.") && s.endsWith("Subapp")).toList());
        // A module's manifest names its subapps, whatever their package.
        for (String className : ModuleRegistry.getSubappClasses()) {
            if (!found.contains(className)) found.add(className);
        }
        subappClasses = List.copyOf(found);

        // Load directly using row class
        subappInfo = new LinkedHashMap<>();
        AppCfgJson.load(subappInfo, SubappInfoRowCfg.class);

        for (String className : subappClasses) {
            if (!subappInfo.containsKey(className)) {
                SubappInfoRowCfg row = new SubappInfoRowCfg(className);
                subappInfo.put(className, row);
            }
        }

        pruneUnprovidedSubappRows();

        for (SubappInfoRowCfg row : subappInfo.values()) {
            if (row.className.equals(DEFAULT_SUBAPP_CLASS)) {
                row.setEnabled(true);
            } else if (isSubappAlwaysEnabled(row.className)) {
                row.setEnabled(true);
            }
        }

        // Instantiate enabled subapps
        for (SubappInfoRowCfg row : subappInfo.values()) {
            if (row.isEnabled()) {
                Subapp subapp = instantiateSubapp(row.getClassName());
                if (subapp != null) {
                    subapps.put(row.getClassName(), subapp);
                    if (row.getClassName().equals(DEFAULT_SUBAPP_CLASS)) {
                        defaultSubapp = (DefaultSubapp) subapp;
                    }
                }
            }
        }


        // Create producer and register
        subappsTabProducer = new SubappsTabProducer(subappInfo);
        OptionsDlg.addTabProducer(subappsTabProducer);

        // Add menu item
        MenuItem subappsItem = new MenuItem(appMenu.getOptionsMenu(), SWT.PUSH);
        subappsItem.setText("&Subapps...");
        subappsItem.addListener(SWT.Selection, e -> openSubappsOptions());

        modulesTabProducer = new ModulesTabProducer(ModuleRegistry.getModules());
        OptionsDlg.addTabProducer(modulesTabProducer);

        MenuItem modulesItem = new MenuItem(appMenu.getOptionsMenu(), SWT.PUSH);
        modulesItem.setText("&Modules...");
        modulesItem.addListener(SWT.Selection, e -> openModulesOptions());

        // Initialize DefaultSubapp first (so Log View appears before separator)
        defaultSubapp.initSubapp();

        new MenuItem(appMenu.getOptionsMenu(), SWT.SEPARATOR);

        // Initialize remaining subapps
        for (Map.Entry<String, Subapp> entry : subapps.entrySet()) {
            if (entry.getValue() != defaultSubapp) {
                try {
                    initSubapp(entry.getValue());
                } catch (Exception | LinkageError e) {
                    // LinkageError too: a module built against a different japp fails that way,
                    // and one bad subapp must not stop the rest of the startup.
                    log.error("Cannot initialize subapp: " + entry.getKey(), e);
                }
            }
        }

        // Create menu items for all subapps (sorted)
        rebuildSubappMenuItems();
    }

    protected void stopSubapps() {
        for (Map.Entry<String, Subapp> entry : subapps.entrySet()) {
            if (entry.getValue() != defaultSubapp) {
                entry.getValue().stopSubapp();
            }
        }

        defaultSubapp.stopSubapp();
    }

    protected void notifyAppConfigChanged() {
        for (Subapp subapp : subapps.values()) {
            subapp.onAppConfigChanged();
        }
    }

    @Override
    public void onOptionsDlgApply(com.sodol.japp.ui.options.CfgUI cfgUI) {
        super.onOptionsDlgApply(cfgUI);
        notifyAppConfigChanged();
    }

    protected void restorePinnedFrames() {
        // Load directly using row class
        pinnedFrames = new LinkedHashMap<>();
        AppCfgJson.load(pinnedFrames, PinnedFrameRowCfg.class);

        List<PinnedFrameRowCfg> sorted = new ArrayList<>(pinnedFrames.values());

        sorted.sort(new Comparator<PinnedFrameRowCfg>() {
            @Override
            public int compare(PinnedFrameRowCfg o1, PinnedFrameRowCfg o2) {
                return o1.compareTo(o2);
            }
        });

        Map<DSPanel, ContentFrame> selectedFrames = new HashMap<>();

        for (PinnedFrameRowCfg pinnedFrameRowCfg : sorted) {
            try {
                FrameIdCfg cfg = pinnedFrameRowCfg.getFrameId();
                String frameClassName = cfg.getFrameClass();

                // Multi-instance or singleton not found - ask subapp
                Subapp subapp = subapps.get(cfg.getSubappClass());
                if (subapp == null) {
                    log.warn("Subapp not found for pinned frame: {}", cfg.getSubappClass());
                    continue;
                }

                ContentFrame frame;

                //frame = getExistingSingleton(frameClassName);
                //if (frame == null) {
                frame = subapp.getOrCreateFrame(frameClassName, cfg.getId());
                //}

                if (frame == null) {
                    log.warn("Could not create frame from: {}", cfg);
                    continue;
                }

                frame.setPinned(true);

                route(frame, pinnedFrameRowCfg.panel);

                if (pinnedFrameRowCfg.isSelected()) {
                    selectedFrames.put(frame.panel, frame);
                }

            } catch (Exception e) {
                log.error("Cannot restore pinned frame: {}", pinnedFrameRowCfg.getFrameId(), e);
            }
        }

        for (Map.Entry<DSPanel, ContentFrame> entry : selectedFrames.entrySet()) {
            entry.getKey().setSelection(entry.getValue().getTabIndex());
        }


    }

    protected void initBaseAppPhase01() {
        // Register ErrorCollector as UIAppender listener to receive ERROR events
        UIAppender uiAppender = AppLogger.getUIAppender();
        if (uiAppender != null) {
            uiAppender.addListener(errorCollector);
        }

        staging = new DSPanel(null, getShell(), PanelName.STAGING);
        staging.setVisible(false);
        staging.setLayoutData(new GridData(0, 0));

        if (layout == null) {
            layout = new ThreePanelLayout(contentArea);
        }

        layout.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        layout.initialize();

        //statusBar.populateDemo();
        //toolbar.populateDemo();


        layoutCombo = new Combo(toolbar.getSectionRight().getComposite(), SWT.DROP_DOWN | SWT.READ_ONLY);
        layoutCombo.setItems(Arrays.stream(LayoutName.values()).map(LayoutName::displayName).toArray(String[]::new));
        updateLayoutCombo();

        layoutCombo.addListener(SWT.Selection, this::onLayoutComboboxSelectionChange);


        toolbar.requestLayout();

        contentArea.layout(true, true);

        // Global focus filter: detects cross-panel focus changes
        getDisplay().addFilter(SWT.FocusIn, this::onFocusIn);
    }

    @Override
    protected void init(String[] args) {
        Globals.app = this;

        super.init(args);

        // Create debug cursor image and cursor BEFORE starting debug API server
        // (server activates cursor on start, so cursor must exist)
        this.debugCursorImage = new DebugCursorImage();
        debugCursorImage.create();
        this.debugCursor = new DebugCursor(this, debugCursorImage);

        // Create and start debug API server (if not disabled)
        this.debugApiServer = new DebugApiServer(this);
        if (!isNoDebugApiFlag()) {
            debugApiServer.start();
        }

        // Load file path favorites (before subapps need it)
        filePathFavorites = new FilePathFavoritesCfg();
        filePathFavorites.loadCfg(getFilePathFavoritesPath());

        initBaseAppPhase01();

        layout.setActiveFrameListener(this::onLayoutActiveFrameChanged);

        initSubapps();

        restorePinnedFrames();

    }


    private void onLayoutComboboxSelectionChange(Event e) {
        int idx = layoutCombo.getSelectionIndex();
        if (idx >= 0 && idx < LayoutName.values().length) {
            switchLayout(LayoutName.values()[idx]);
            //this.getApp().getFrameManager().saveCurrentLayout();
            shell.forceFocus();
        }
    }

    /**
     * Switch layout. Captures current frame locations, moves to staging,
     * then routes to new layout using refit.
     */
    public void switchLayout(LayoutName name) {
        DSLayout oldLayout = layout;

        // 1. Capture panel -> frames
        Map<PanelName, List<ContentFrame>> snapshot = new EnumMap<>(PanelName.class);
        for (PanelName pn : oldLayout.getAvailablePanels()) {
            snapshot.put(pn, oldLayout.getPanel(pn).getFrames());
        }

        // 2. Move all to staging
        for (var frames : snapshot.values()) {
            for (var f : frames) {
                f.moveTo(staging);
            }
        }
        //activeFrame = null;

        GridData gd = (GridData) oldLayout.getLayoutData();
        if (gd != null) gd.exclude = true;
        oldLayout.setVisible(false);

        //this.getApp().getDisplay().asyncExec(() -> oldLayout.dispose());

        // Create new layout (loads its own persisted weights)
        DSLayout newLayout = createLayout(name);
        layout = newLayout;


        // 4. Route with refit
        for (var e : snapshot.entrySet()) {
            PanelName target = newLayout.refit(e.getKey());
            if (target == PanelName.STAGING) continue;
            for (var f : e.getValue()) {
                route(f, target);
            }
        }

        log.debug("Layout switched: {} panels captured, frames rerouted", snapshot.size());
    }

    protected DSLayout createLayout(LayoutName name) {

        DSLayout layout = switch (name) {
            case EMPTY -> new EmptyLayout(contentArea);
            case CENTER_LOG -> new CenterLogLayout(contentArea);
            case THREE_PANEL -> new ThreePanelLayout(contentArea);
            case FIVE_PANEL -> new FivePanelLayout(contentArea);
            case SEVEN_PANEL -> new SevenPanelLayout(contentArea);
        };

        layout.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Load persisted weights and build UI
        //AppSettings2.load(layout);
        layout.initialize();

        contentArea.layout(true);

        // Route frames to initial panels
        //this.getApp().routeAllOnLayoutCreateOrChange(layout, layoutName);

        // Apply global font to all frames
        //notifyGlobalFontChanged(this.getApp().getAppFont());

        log.debug("Layout created: {}", layout.getLayoutName());

        layout.setActiveFrameListener(this::onLayoutActiveFrameChanged);

        return layout;
    }

    protected void onLayoutActiveFrameChanged() {
        getStatusBar().activeFrameLabel.setText("AF: " + layout.getActiveFrame());
        getStatusBar().layout(true);
    }

    @Override
    public DSPanel getStaging() {
        return staging;
    }

    @Override
    public BaseAppMenu getMenu() {
        return appMenu;
    }

    @Override
    public void setSaveHandler(Runnable handler) {
        appMenu.setSaveHandler(handler);
        toolbar.setSaveHandler(handler);
    }

    @Override
    public List<String> getAppClasses() {
        return appClasses;
    }

    @Override
    public String getBuildNumber() {
        return "";
    }

    @Override
    public Image getAppIcon() {
        return appIcon;
    }

    @Override
    public Font createFont(Display display, String name, int size, int style) {
        return null;
    }

    @Override
    public Font createFont() {
        return null;
    }

    @Override
    public void removeFrame(ContentFrame frame) {
        // Remove from current panel
        if (frame.getPanel() != null) {
            frame.getPanel().removeFrame(frame);
        }
        // Clear active if this was the active frame
        //if (frame == activeFrame) {
        //    activeFrame = null;
        //}
    }

    @Override
    public void showAndActivateFrame(ContentFrame frame) {
        if (frame == null) {
            log.warn("showAndActivateFrame called with null");
            return;
        }

        if (frame.getPanel() == staging) {
            // Hidden, show it first
            show(frame);
        } else {
            // Already visible, just select and activate
            CTabItem tabItem = frame.getTabItem();
            if (tabItem != null) {
                frame.getPanel().setSelection(tabItem);
            }
            activate(frame);
        }
    }

    /**
     * Open the Subapps Options dialog.
     */
    protected void openSubappsOptions() {
        OptionsDlg dialog = new OptionsDlg(shell, subappsTabProducer);
        if (dialog.open()) {
            // Handle immediate enable/disable
            for (SubappInfoRowCfg row : subappInfo.values()) {
                String className = row.getClassName();
                boolean wasEnabled = subapps.containsKey(className);
                boolean nowEnabled = row.isEnabled();

                if (wasEnabled && !nowEnabled) {
                    // Disable: stop and remove subapp
                    Subapp subapp = subapps.get(className);
                    if (!subapp.canStopSubapp()) {
                        row.setEnabled(true);
                        continue;
                    }
                    subapp.saveSubapp();
                    subapp.stopSubapp();
                    subapps.remove(className);
                    log.info("Disabled subapp: {}", className);
                } else if (!wasEnabled && nowEnabled) {
                    // Enable: instantiate and init
                    Subapp subapp = instantiateSubapp(className);
                    if (subapp != null) {
                        subapps.put(className, subapp);
                        try {
                            subapp.initSubapp();
                            log.info("Enabled subapp: {}", className);
                        } catch (Exception | LinkageError e) {
                            log.error("Cannot initialize subapp: {}", className, e);
                            subapps.remove(className);
                            row.setEnabled(false);
                        }
                    }
                }
            }

            rebuildSubappMenuItems();

            // Save directly using row class
            AppCfgJson.save(subappInfo, SubappInfoRowCfg.class);
            log.info("Subapp options saved");
        }
    }

    /**
     * Open the Modules Options dialog. Modules are loaded at startup, so edits are saved here and
     * take effect on the next start: a module's loader cannot be dropped from a running app.
     */
    protected void openModulesOptions() {
        OptionsDlg dialog = new OptionsDlg(shell, modulesTabProducer);
        if (!dialog.open()) {
            return;
        }

        ModuleRegistry.save();
        log.info("Module options saved: {} entries", ModuleRegistry.getModules().size());

        // Load what was just enabled, without a restart. Its subapps join the Subapps dialog,
        // where they are started as any other. A module that fails to load is reported there and
        // changes nothing else.
        List<String> loaded = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        boolean restartNeeded = false;

        for (ModuleRowCfg row : ModuleRegistry.getModules().values()) {
            if (row.isEnabled() && !ModuleRegistry.isLoaded(row)) {
                List<String> provided = ModuleRegistry.addModule(row);
                if (provided.isEmpty()) {
                    failed.add(row.getId());
                    continue;
                }
                loaded.add(row.getId());
                registerModuleSubapps(provided);
            } else if (!row.isEnabled() && ModuleRegistry.isLoaded(row)) {
                restartNeeded = true;
            }
        }

        int rowsBefore = subappInfo.size();
        pruneUnprovidedSubappRows();
        if (!loaded.isEmpty() || subappInfo.size() != rowsBefore) {
            AppCfgJson.save(subappInfo, SubappInfoRowCfg.class);
        }
        showModulesResult(loaded, failed, restartNeeded);
    }

    /**
     * Drop subapp rows nothing provides any more — what a module removed from the configuration
     * leaves behind. A module that is merely disabled, or that failed to load, still claims its
     * subapps, so those rows and their enabled state survive. A row whose subapp is running is
     * kept too: its classes stay loaded until the next start.
     */
    protected void pruneUnprovidedSubappRows() {
        List<String> claimed = ModuleRegistry.getClaimedSubappClasses();
        subappInfo.keySet().removeIf(className -> {
            if (subappClasses.contains(className) || claimed.contains(className)) return false;
            if (subapps.containsKey(className)) return false;
            log.info("Dropping subapp row with no provider: {}", className);
            return true;
        });
    }

    /** Make a newly loaded module's subapps known, so they appear in the Subapps dialog. */
    protected void registerModuleSubapps(List<String> classNames) {
        appClasses.addAll(ModuleRegistry.getModuleClasses().stream()
                .filter(s -> !appClasses.contains(s)).toList());
        appClasses.sort(String::compareTo);

        List<String> known = new ArrayList<>(subappClasses);
        for (String className : classNames) {
            if (!known.contains(className)) known.add(className);
            if (!subappInfo.containsKey(className)) {
                subappInfo.put(className, new SubappInfoRowCfg(className));
            }
        }
        subappClasses = List.copyOf(known);
    }

    private void showModulesResult(List<String> loaded, List<String> failed, boolean restartNeeded) {
        StringBuilder message = new StringBuilder();
        if (!loaded.isEmpty()) {
            message.append("Loaded: ").append(String.join(", ", loaded))
                    .append(".\nStart the subapps it provides in Options > Subapps.\n\n");
        }
        if (!failed.isEmpty()) {
            message.append("Could not be loaded: ").append(String.join(", ", failed))
                    .append(".\nSee the log for the reason; nothing else was affected.\n\n");
        }
        if (restartNeeded) {
            message.append("A disabled module stays loaded until ").append(getAppName())
                    .append(" restarts.\n\n");
        }
        if (message.isEmpty()) {
            return;
        }

        MessageBox box = new MessageBox(shell,
                (failed.isEmpty() ? SWT.ICON_INFORMATION : SWT.ICON_WARNING) | SWT.OK);
        box.setText("Modules");
        box.setMessage(message.toString().trim());
        box.open();
    }

    /**
     * Instantiate a subapp by class name via reflection.
     */
    private Subapp instantiateSubapp(String className) {
        try {
            Class<?> clazz = ModuleRegistry.loadClass(className);
            Constructor<?> ctor = clazz.getConstructor(App.class);
            return (Subapp) ctor.newInstance(this);
        } catch (Exception | LinkageError e) {
            // LinkageError too: a module class compiled against a different japp fails on the
            // missing member rather than throwing, and that must not reach the caller.
            log.error("Failed to instantiate subapp: {}", className, e);
            return null;
        }
    }

    /**
     * Rebuild all subapp menu items in sorted order.
     */
    private void rebuildSubappMenuItems() {
        // Dispose existing
        for (MenuItem item : subappMenuItems.values()) {
            if (!item.isDisposed()) {
                item.dispose();
            }
        }
        subappMenuItems.clear();

        // Create sorted by tab name
        subapps.values().stream()
                .sorted(Comparator.comparing(Subapp::getOptionsDlgTabName))
                .forEach(subapp -> {
                    MenuItem item = new MenuItem(appMenu.getOptionsMenu(), SWT.PUSH);
                    item.setText(subapp.getOptionsDlgTabName() + "...");
                    item.addListener(SWT.Selection, e -> {
                        OptionsDlg dialog = new OptionsDlg(shell, subapp);
                        dialog.open();
                    });
                    subappMenuItems.put(subapp, item);
                });
    }

    /**
     * Hide a frame (move to staging).
     */
    @Override
    public void hide(ContentFrame frame) {
        if (frame == null || frame.getPanel() == staging) {
            return; // Already hidden or null
        }

        // Clear active if this was the active frame
        //if (frame == activeFrame) {
        //    activeFrame = null;
        //}

        DSPanel oldPanel = frame.getPanel();
        oldPanel.removeFrame(frame);

        // Move to staging — updateFrameState() will compute STAGING
        frame.moveTo(staging);

        log.debug("Hidden frame: {}", frame);
    }

    /**
     * Show a hidden frame (move from staging to default panel).
     */
    public void show(ContentFrame frame) {
        if (frame == null || frame.getPanel() != staging) {
            return; // Not hidden or not found
        }

        PanelName targetPanel = frame.getDefaultPanel();
        route(frame, targetPanel);
    }

    /**
     * Activate a frame (give it app-wide focus).
     * Sets activeFrame and calls updateFrameState() on old and new frames.
     * Each frame computes its own correct state from actual conditions.
     */
    @Override
    public void activate(ContentFrame frame) {

        CTabItem tabItem = frame.getTabItem();
        if (tabItem != null) {
            DSPanel panel = frame.getPanel();
            panel.setSelection(tabItem);
        }
        frame.setFocus();

/*
        if (frame == null || frame == activeFrame) {
            return;
        }

        ContentFrame oldActive = activeFrame;
        activeFrame = frame;

        if (oldActive != null) oldActive.updateFrameState();
        frame.updateFrameState();

        log.trace("Activated frame: {}", frame);
*/

    }

    /**
     * Display filter for SWT.FocusIn events.
     * Walks the parent chain of the focused control to find the enclosing ContentFrame.
     * If found and different from the current activeFrame, updates both frames' states.
     */
    private void onFocusIn(Event event) {

//        log.trace("{}", event);
//
//        Widget widget = event.widget;
//
//        log.trace(widget.toString());
//
//        if (!(widget instanceof Control control)) {
//            return;
//        }
//
//        // Build ancestor chain for diagnostics
//        if (log.isTraceEnabled()) {
//            StringBuilder chain = new StringBuilder();
//            Control c = control;
//            while (c != null) {
//                if (chain.length() > 0) chain.append(" → ");
//                chain.append(c.getClass().getSimpleName());
//                c = c.getParent();
//            }
//            log.trace("Ancestor chain: {}", chain);
//        }
//
//        ContentFrame frame = findAncestorFrame(control);
//        if (frame == null) {
//            log.trace("Parent frame not found");
//            return;
//        }
//
//        if (frame == activeFrame) {
//            log.trace("It's already active frame");
//        }
//
//        ContentFrame oldActive = activeFrame;
//        activeFrame = frame;
//
//        if (oldActive != null) {
//            oldActive.updateFrameState();
//        }
//
//        frame.updateFrameState();
    }

    /**
     * Walk the parent chain of a control to find the enclosing ContentFrame.
     */
    private ContentFrame findAncestorFrame(Control control) {
        while (control != null) {
            if (control instanceof ContentFrame frame) return frame;
            control = control.getParent();
        }
        return null;
    }

    /**
     * Get the currently active frame.
     */
/*
    public ContentFrame getActiveFrame() {
        return activeFrame;
    }
*/

    /**
     * Route a frame to a panel.
     */
    @Override
    public void route(ContentFrame frame, PanelName targetPanelName) {
        if (targetPanelName == null || targetPanelName == PanelName.STAGING) {
            hide(frame);
            return;
        }

        if (layout == null) {
            log.warn("No layout available for routing");
            return;
        }

        DSPanel targetPanel = layout.getPanel(targetPanelName);
        if (targetPanel == null) {
            // Panel doesn't exist in current layout - try refit
            PanelName refitted = layout.refit(targetPanelName);
            if (refitted != null) {
                log.debug("Panel {} not available, refitting to {} for frame {}",
                        targetPanelName, refitted, frame);
                targetPanelName = refitted;
                targetPanel = layout.getPanel(targetPanelName);
            }
            if (targetPanel == null) {
                log.debug("Panel {} not available, hiding frame {}", targetPanelName, frame);
                hide(frame);
                return;
            }
        }

        DSPanel oldPanel = frame.getPanel();
        if (oldPanel == targetPanel) {
            return; // Already there
        }

        // Remove from old panel's tabs
        oldPanel.removeFrame(frame);

        // Move to new panel
        frame.moveTo(targetPanel);
        CTabItem tabItem = frame.getTabItem();

        // Select and activate
        targetPanel.setSelection(tabItem);
        activate(frame);

        log.trace("Routed frame {} to panel {}", frame, targetPanelName);
    }


    @Override
    public DSLayout getLayout() {
        return layout;
    }

    /**
     * Get the location (panel) of a frame.
     */
    @Override
    public PanelName getLocation(ContentFrame frame) {
        if (frame == null) {
            return PanelName.STAGING;
        }
        DSPanel panel = frame.getPanel();
        return panel != null ? panel.getName() : PanelName.STAGING;
    }

    /**
     * Get all frames (in all panels, registered, and staging).
     *
     * @return List of all frames
     */
    @Override
    public List<ContentFrame> getAllFrames() {
        List<ContentFrame> all = new ArrayList<>();

        // Visible panels
        if (layout != null) {
            for (PanelName pn : layout.getAvailablePanels()) {
                DSPanel panel = layout.getPanel(pn);
                if (panel != null) {
                    all.addAll(panel.getFrames());
                }
            }
        }

        // Staging (hidden frames)
        all.addAll(staging.getFrames());

        return all;
    }

    /**
     * Get all frames currently in staging (hidden).
     */
    public List<ContentFrame> getAllFramesInStaging() {
        return staging.getFrames();
    }

    /**
     * Find an existing frame by class name.
     */
    private ContentFrame findFrameByClass(String frameClassName) {
        for (ContentFrame frame : getAllFrames()) {
            if (frame.getClass().getName().equals(frameClassName)) {
                return frame;
            }
        }
        return null;
    }

    /**
     * Get the subapp info map for tab producers.
     */
    public Map<String, SubappInfoRowCfg> getSubappInfo() {
        return subappInfo;
    }

    /**
     * Save pinned frames to JSON.
     */
    public void savePinnedFrames() {
        pinnedFrames.clear();
        List<ContentFrame> frames = getAllFrames();
        for (ContentFrame frame : frames) {
            if (frame.isPinned()) {
                FrameIdCfg frameIdCfg = FrameIdCfg.from(frame);
                PinnedFrameRowCfg pinnedFrameRowCfg = new PinnedFrameRowCfg();
                pinnedFrameRowCfg.frameId = frameIdCfg;
                pinnedFrameRowCfg.panel = frame.getPanel().getName();
                pinnedFrameRowCfg.tabIndex = frame.getTabIndex();
                pinnedFrameRowCfg.selected = (frame.getTabItem() == frame.getPanel().getSelection());
                pinnedFrames.put(frameIdCfg, pinnedFrameRowCfg);
            }
        }
        AppCfgJson.save(pinnedFrames, PinnedFrameRowCfg.class);
    }

    /**
     * Save layout weights and pinned frames. Called from File → Save Layout menu.
     */
    @Override
    public void saveLayoutAndFrames() {
        savePinnedFrames();
        saveCfg();  // Saves layout via @DS_ORM (saveToNode calls saveWeights)
        log.info("Layout saved");
    }

    @Override
    protected void onAppClose() {
        // Query all frames before allowing exit (sequential, fail-fast)
        List<ContentFrame> allFrames = getAllFrames();
        log.debug("onAppClose: checking {} frames", allFrames.size());

        prepareNextFrame(allFrames, 0, allApproved -> {
            if (!allApproved) {
                log.info("Exit cancelled by frame");
                forceExit = false;  // Reset flag so user can try again
                return;
            }

            // All frames approved — proceed with shutdown
            savePinnedFrames();

            // Save file path favorites
            filePathFavorites.saveCfg(getFilePathFavoritesPath());

            // Deactivate and dispose debug cursor
            if (debugCursor != null) {
                debugCursor.deactivate();
            }
            if (debugCursorImage != null) {
                debugCursorImage.dispose();
            }

            // Stop debug API server
            DebugApiServer.stop();

            stopSubapps();

            // Now actually close (saves window state, disposes resources)
            actuallyClose();
        });
    }

    /**
     * Ask frames sequentially if they allow exit. Fail-fast on any veto.
     */
    private void prepareNextFrame(List<ContentFrame> frames, int index, Consumer<Boolean> onComplete) {
        if (index >= frames.size()) {
            onComplete.accept(true);
            return;
        }

        ContentFrame frame = frames.get(index);
        log.debug("Asking frame {} of {}: {}", index + 1, frames.size(), frame.getTitle());

        frame.prepareForExit(approved -> {
            if (!approved) {
                log.debug("Frame vetoed exit: {}", frame.getTitle());
                onComplete.accept(false);  // Stop immediately
                return;
            }
            prepareNextFrame(frames, index + 1, onComplete);
        });
    }

    //protected boolean initialized = false;

    @Override
    public void shellActivated(ShellEvent e) {
/*
        if (!initialized) {
            initialized = true;

            log.trace("shell activated for the first time");

            // Give focus to CENTER_LEFT's active tab on startup
            DSPanel centerLeft = layout.getPanel(PanelName.CENTER_LEFT);
            if (centerLeft != null) {
                CTabItem selected = centerLeft.getSelection();
                if (selected != null && selected.getControl() instanceof ContentFrame frame) {
                    //activate(frame);
                    log.trace("Setting focus to: {}", frame);
                    frame.setFocus();
                }
            }

        }

*/
    }

    public static void main(String[] args) {
        new BaseApp().run(args);
    }

    @Override
    public DefaultSubapp getdefaultSubapp() {
        return this.defaultSubapp;
    }

    @Override
    public <T extends Subapp> T getSubapp(Class<T> type) {
        for (Subapp s : subapps.values()) {
            if (type.isInstance(s)) return type.cast(s);
        }
        return null;
    }

    @Override
    public <T> T findSubapp(Class<T> type) {
        for (Subapp s : subapps.values()) {
            if (type.isInstance(s)) return type.cast(s);
        }
        return null;
    }

    @Override
    public <T> List<T> findSubapps(Class<T> type) {
        return subapps.values().stream().filter(type::isInstance).map(type::cast).toList();
    }

    @Override
    public void onShellOpen() {
        log.trace("shell open");

        // Give focus to CENTER_LEFT's active tab on startup.
        // Must use asyncExec — shell.open() queues activation/focus events that
        // haven't been dispatched yet. A synchronous setFocus() here gets overridden
        // by those pending events. asyncExec runs after they're all processed.
        DSPanel centerLeft = layout.getPanel(PanelName.CENTER_LEFT);
        if (centerLeft != null) {
            CTabItem selected = centerLeft.getSelection();
            if (selected != null && selected.getControl() instanceof ContentFrame frame) {
                log.trace("Scheduling focus to: {}", frame);
                getDisplay().asyncExec(frame::setFocus);
            }
        }
    }
}
