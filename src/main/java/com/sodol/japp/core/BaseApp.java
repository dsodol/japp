package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_ORM_POLY;
import com.sodol.japp.core.cfg.DS_ORM_SEPARATE;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.core.layouts.*;
import com.sodol.japp.ui.options.OptionsDlgTabProducer;
import com.sodol.japp.ui.options.OptionsDialog;
import com.sodol.japp.ui.options.SubappsTabProducer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;

public class BaseApp extends BaseApp_GUI_Foundation implements DS_SingleRowCfg, App {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String DEFAULT_SUBAPP_CLASS = "com.sodol.japp.subapps.default_subapp.DefaultSubapp";

    @DS_ORM
    @DS_ORM_POLY(args = {"contentArea"})
    protected DSLayout layout;

    private Combo layoutCombo;

    private DSPanel staging;

    protected List<String> subappClasses;

    @DS_ORM
    @DS_ORM_SEPARATE
    protected SubappInfoCfg subappInfoCfg = new SubappInfoCfg();

    protected SubappsTabProducer subappsTabProducer;

    protected Subapp defaultSubapp;
    protected Map<String, Subapp> subapps = new LinkedHashMap<>();
    private Map<String, MenuItem> subappMenuItems = new HashMap<>();

    // Currently active frame (null if none)
    protected FrameId activeFrameId = null;

    protected PinnedFramesCfg pinnedFramesCfg = new PinnedFramesCfg();

    public BaseApp() {
        super();

    }

    public static void main(String[] args) {
        new BaseApp().run(args);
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

    @Override
    protected void init(String[] args) {

        Globals.app = this;

        super.init(args);

        staging = new DSPanel(getShell(), PanelName.STAGING);
        staging.setVisible(false);
        staging.setLayoutData(new GridData(0, 0));

        if (layout==null) {
            layout = new ThreePanelLayout(contentArea);
        }

        layout.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        layout.initialize();

        //statusBar.populateDemo();
        //toolbar.populateDemo();

        
        layoutCombo = new Combo(toolbar.getSectionRight(), SWT.DROP_DOWN | SWT.READ_ONLY);
        layoutCombo.setItems(Arrays.stream(LayoutName.values()).map(LayoutName::displayName).toArray(String[]::new));
        updateLayoutCombo();

        layoutCombo.addListener(SWT.Selection, this::onLayoutComboboxSelectionChange);



        toolbar.requestLayout();

        contentArea.layout(true, true);

        /// //////////////////

        subappClasses = appClasses.stream().filter(s -> s.startsWith("com.sodol.japp.subapps.") && s.endsWith("Subapp")).collect(Collectors.toUnmodifiableList());

        subappInfoCfg.loadCfg();

        for (String className : subappClasses) {
            if (!subappInfoCfg.getRows().containsKey(className)) {
                SubappInfoRowCfg row = new SubappInfoRowCfg(className);
                if (className.equals(DEFAULT_SUBAPP_CLASS)) {
                    row.setEnabled(true);
                }
                subappInfoCfg.getRows().put(className, row);
            }
        }

        // Instantiate enabled subapps
        for (SubappInfoRowCfg row : subappInfoCfg.getRows().values()) {
            if (row.isEnabled()) {
                Subapp subapp = instantiateSubapp(row.getClassName());
                if (subapp != null) {
                    subapps.put(row.getClassName(), subapp);
                    if (row.getClassName().equals(DEFAULT_SUBAPP_CLASS)) {
                        defaultSubapp = subapp;
                    }
                }
            }
        }

        // Initialize all subapps (after all are in map)
        for (Map.Entry<String, Subapp> entry : subapps.entrySet()) {
            entry.getValue().initSubapp();
            createSubappOptionsMenuItem(entry.getKey(), entry.getValue());
        }

        // Create producer and register
        subappsTabProducer = new SubappsTabProducer(subappInfoCfg);
        OptionsDialog.addTabProducer(subappsTabProducer);

        // Add menu item
        MenuItem subappsItem = new MenuItem(appMenu.getOptionsMenu(), SWT.PUSH);
        subappsItem.setText("&Subapps...");
        subappsItem.addListener(SWT.Selection, e -> openSubappsOptions());

        /// ///////////////////////

        pinnedFramesCfg.loadCfg();

        List<PinnedFrameRowCfg> sorted = new ArrayList<>(pinnedFramesCfg.getRows().values());

        sorted.sort(new Comparator<PinnedFrameRowCfg>() {
            @Override
            public int compare(PinnedFrameRowCfg o1, PinnedFrameRowCfg o2) {
                return o1.compareTo(o2);
            }
        });


        for (PinnedFrameRowCfg pinnedFrameRowCfg: sorted) {
            try {
                FrameId frameId = pinnedFrameRowCfg.getFrameId().toFrameId();

                Subapp subapp = subapps.get(frameId.subappClass.getName());

                ContentFrame frame = subapp.getOrCreateFrameFromId(frameId);

                frame.setPinned(true);

                route(frame, pinnedFrameRowCfg.panel);

            } catch (Exception e) {
                log.error("Cannot create frameId from "+pinnedFrameRowCfg.getFrameId());
            }
        }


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

        // 1. Capture panel → frames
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
        //activeFrameId = null;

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
                //route(f.getId(), target);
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

        return layout;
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
    public List<String> getAppClasses() {
        return List.of();
    }

    @Override
    public String getBuildNumber() {
        return "";
    }

    @Override
    public Image getAppIcon() {
        return null;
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

    }

    @Override
    public void showAndActivateFrame(FrameId id) {

    }

    /**
     * Open the Subapps Options dialog.
     */
    protected void openSubappsOptions() {
        OptionsDialog dialog = new OptionsDialog(shell, subappsTabProducer);
        if (dialog.open()) {
            // Handle immediate enable/disable
            for (SubappInfoRowCfg row : subappInfoCfg.getRows().values()) {
                String className = row.getClassName();
                boolean wasEnabled = subapps.containsKey(className);
                boolean nowEnabled = row.isEnabled();

                if (wasEnabled && !nowEnabled) {
                    // Disable: remove menu item, stop and remove subapp
                    removeSubappOptionsMenuItem(className);
                    Subapp subapp = subapps.remove(className);
                    subapp.saveSubapp();
                    subapp.stopSubapp();
                    log.info("Disabled subapp: {}", className);
                } else if (!wasEnabled && nowEnabled) {
                    // Enable: instantiate, init and create menu item
                    Subapp subapp = instantiateSubapp(className);
                    if (subapp != null) {
                        subapps.put(className, subapp);
                        subapp.initSubapp();
                        createSubappOptionsMenuItem(className, subapp);
                        log.info("Enabled subapp: {}", className);
                    }
                }
            }

            subappInfoCfg.saveCfg();
            log.info("Subapp options saved");
        }
    }

    /**
     * Instantiate a subapp by class name via reflection.
     */
    private Subapp instantiateSubapp(String className) {
        try {
            Class<?> clazz = Class.forName(className);
            Constructor<?> ctor = clazz.getConstructor(App.class);
            return (Subapp) ctor.newInstance(this);
        } catch (Exception e) {
            log.error("Failed to instantiate subapp: {}", className, e);
            return null;
        }
    }

    /**
     * Create Options menu item for a subapp if it has a TabProducer.
     */
    private void createSubappOptionsMenuItem(String className, Subapp subapp) {
        OptionsDlgTabProducer producer = subapp.getOptionsTabProducer();
        if (producer != null) {
            MenuItem item = new MenuItem(appMenu.getOptionsMenu(), SWT.PUSH);
            item.setText(producer.getTabName() + "...");
            item.addListener(SWT.Selection, e -> {
                OptionsDialog dialog = new OptionsDialog(shell, producer);
                dialog.open();
            });
            subappMenuItems.put(className, item);
        }
    }

    /**
     * Remove Options menu item for a subapp.
     */
    private void removeSubappOptionsMenuItem(String className) {
        MenuItem item = subappMenuItems.remove(className);
        if (item != null && !item.isDisposed()) {
            item.dispose();
        }
    }

    public ContentFrame getFrame(FrameId frameId) {
        // Check visible panels
        if (layout != null) {
            for (PanelName pn : layout.getAvailablePanels()) {
                DSPanel panel = layout.getPanel(pn);
                if (panel != null) {
                    ContentFrame frame = panel.getFrame(frameId);
                    if (frame != null) {
                        return frame;
                    }
                }
            }
        }
        // Check staging (for hidden frames)
        return staging.getFrame(frameId);
    }

    public void hide(FrameId frameId) {
        ContentFrame frame = getFrame(frameId);
        if (frame == null || frame.getPanel() == staging) {
            log.error("Frame is not found: "+frameId);
            return; // Already hidden or not found
        }

        // Clear active if this was the active frame
        if (frameId.equals(activeFrameId)) {
            activeFrameId = null;
        }

        DSPanel oldPanel = frame.getPanel();
        oldPanel.removeFrame(frameId);

        // Move to staging and set state
        frame.moveTo(staging);
        frame.setFrameState(FrameState.STAGING);

        log.debug("Hidden frame: {}", frameId);
    }

    /**
     * Show a hidden frame (move from staging to default panel).
     */
    public void show(FrameId frameId) {
        ContentFrame frame = getFrame(frameId);
        if (frame == null || frame.getPanel() != staging) {
            return; // Not hidden or not found
        }

        PanelName targetPanel = frame.getDefaultPanel();
        route(frameId, targetPanel);
    }

    /**
     * Show a frame and activate it.
     * If already visible, just activates it.
     */
    public void showAndActivate(FrameId frameId) {
        ContentFrame frame = getFrame(frameId);
        if (frame == null) {
            log.warn("Unknown frame: {}", frameId);
            return;
        }

        if (frame.getPanel() == staging) {
            // Hidden, show it first
            show(frameId);
        } else {
            // Already visible, just select and activate
            CTabItem tabItem = frame.getTabItem();
            if (tabItem != null) {
                frame.getPanel().setSelection(tabItem);
            }
            activate(frameId);
        }
    }

    /**
     * Activate a frame.
     * Called by DSPanel when a tab is selected.
     * Sets previous frame to ROUTED_BACKGROUND, new frame to ROUTED_VISIBLE.
     */
    public void activate(FrameId frameId) {
        if (frameId == null || frameId.equals(activeFrameId)) {
            return;
        }

        // Deactivate previous (ROUTED_VISIBLE -> ROUTED_BACKGROUND)
        if (activeFrameId != null) {
            ContentFrame prev = getFrame(activeFrameId);
            if (prev != null) {
                prev.setFrameState(FrameState.ROUTED_BACKGROUND);
            }
        }

        // Activate new (-> ROUTED_VISIBLE)
        activeFrameId = frameId;
        ContentFrame frame = getFrame(frameId);
        if (frame != null) {
            frame.setFrameState(FrameState.ROUTED_VISIBLE);
            log.trace("Activated frame: {}", frameId);
        }
    }

    /**
     * Get the currently active frame.
     */
    public ContentFrame getActiveFrame() {
        return activeFrameId != null ? getFrame(activeFrameId) : null;
    }

    public void route(FrameId frameId, PanelName targetPanelName) {
        ContentFrame frame = getFrame(frameId);
        if (frame == null) {
            log.error("Unknown frame: {}", frameId);
            return;
        }
        route(frame, targetPanelName);
    }

    public void route(ContentFrame frame, PanelName targetPanelName) {
        if (targetPanelName == null || targetPanelName == PanelName.STAGING) {
            hide(frame.getId());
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
                        targetPanelName, refitted, frame.getId());
                targetPanelName = refitted;
                targetPanel = layout.getPanel(targetPanelName);
            }
            if (targetPanel == null) {
                log.debug("Panel {} not available, hiding frame {}", targetPanelName, frame.getId());
                hide(frame.getId());
                return;
            }
        }

        DSPanel oldPanel = frame.getPanel();
        if (oldPanel == targetPanel) {
            return; // Already there
        }

        // Remove from old panel's tabs
        oldPanel.removeFrame(frame.getId());

        // Move to new panel
        frame.moveTo(targetPanel);
        CTabItem tabItem = frame.getTabItem();

        // Select and activate
        targetPanel.setSelection(tabItem);
        activate(frame.getId());

        log.trace("Routed frame {} to panel {}", frame.getId(), targetPanelName);
    }


    @Override
    public DSLayout getLayout() {
        return layout;
    }

    public PanelName getLocation(FrameId frameId) {
        if (layout != null) {
            for (PanelName pn : layout.getAvailablePanels()) {
                DSPanel panel = layout.getPanel(pn);
                if (panel != null && panel.getFrame(frameId) != null) {
                    return pn;
                }
            }
        }
        return PanelName.STAGING;
    }

    /**
     * Get all frames (in all panels, registered, and staging).
     *
     * @return List of all frames
     */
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

    @Override
    protected void onAppClose() {
        super.onAppClose();

        pinnedFramesCfg.getRows().clear();
        List<ContentFrame> frames = getAllFrames();
        for (ContentFrame frame: frames) {
            if (frame.isPinned()) {
                FrameIdCfg frameIdCfg = FrameIdCfg.createFromFrameId(frame.getId());
                PinnedFrameRowCfg pinnedFrameRowCfg = new PinnedFrameRowCfg();
                pinnedFrameRowCfg.frameId = frameIdCfg;
                pinnedFrameRowCfg.panel = frame.panel.getName();
                pinnedFrameRowCfg.tabIndex = frame.getTabIndex();
                pinnedFramesCfg.getRows().put(frameIdCfg, pinnedFrameRowCfg);
            }
        }

        pinnedFramesCfg.saveCfg();

    }
}
