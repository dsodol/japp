package com.sodol.dscw;

import com.sodol.dscw.layouts.*;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.subapps.defaultsubapp.*;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Font;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.*;

/**
 * Manages content frame lifecycle and routing.
 *
 * FrameManager is a pure coordinator - it does not store frames.
 * All frames live in panels: either visible layout panels or the hidden staging panel.
 *
 * Responsibilities:
 * - Route frames to panels
 * - Hide frames (move to staging)
 * - Show frames (move from staging)
 * - Track activation (one active frame at a time)
 * - Handle layout switching
 * - Persist frame locations and tab order
 */
public abstract class FrameManagerAbstract implements App, FrameManager {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @Override
    public App getApp() {
        return this;
    }

    protected DSLayout layout;

    private DSPanel staging;

    // Currently active frame (null if none)
    private FrameId activeFrameId = null;

    // File selection listeners (for QuickView integration)
    private final List<FileSelectionListener> fileSelectionListeners = new ArrayList<>();

    /**
     * Create FrameManager with internal staging panel.
     * Call via this.getApp().initFrameManager() after shell is created.
     */

    public void initFrameManager(DSPanel staging) {
        this.staging = staging;
        staging.setVisible(false);
        staging.setLayoutData(new GridData(0, 0));

        // Default layout (no persistence)
        layout = createLayout(LayoutName.CENTER_LOG);

    }

    // =========================================================================
    // Frame Registration
    // =========================================================================

    /**
     * Register a frame with the manager.
     * Calls createContent() then adds to staging.
     *
     * @param frame The frame to register
     */
    public void register(ContentFrame frame) {
        ContentFrame existing = this.getFrame(frame.getId());
        if (existing!=null) {
            return;
        }
        frame.createContent();
        staging.addFrame(frame);
        log.trace("Registered frame: {}", frame.getId());
    }

    // =========================================================================
    // Finding Frames
    // =========================================================================

    /**
     * Get a frame by ID.
     * Searches visible panels, registered frames, and staging.
     *
     * @param frameId Frame identifier
     * @return The frame, or null if not found
     */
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
     * Get all registered frames (alias for getAllFrames for compatibility).
     */
    public List<ContentFrame> getAll() {
        return getAllFrames();
    }

    /**
     * Get all frames currently in staging (hidden).
     */
    public List<ContentFrame> getAllFramesInStaging() {
        return staging.getFrames();
    }

    /**
     * Get frames currently routed to a panel.
     */
    public List<ContentFrame> getFramesInPanel(PanelName panelName) {
        if (layout == null) {
            return Collections.emptyList();
        }
        DSPanel panel = layout.getPanel(panelName);
        if (panel == null) {
            return Collections.emptyList();
        }
        return panel.getFrames();
    }

    /**
     * Get current location of a frame.
     *
     * @return Panel name, or STAGING if hidden
     */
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
     * Check if a frame is hidden (in staging).
     */
    public boolean isHidden(FrameId frameId) {
        ContentFrame frame = getFrame(frameId);
        return frame != null && frame.getPanel() == staging;
    }

    /**
     * Get a frame by its class type.
     *
     * @param type The class type to search for
     * @return The matching frame, or null if not found
     */
    @SuppressWarnings("unchecked")
    public <T extends ContentFrame> T getFrameByType(Class<T> type) {
        for (ContentFrame frame : getAllFrames()) {
            if (type.isInstance(frame)) {
                return (T) frame;
            }
        }
        return null;
    }

    // =========================================================================
    // Routing
    // =========================================================================

    /**
     * Route a frame to a panel (user action - persists immediately).
     * Moves frame from current panel (or staging) to target panel.
     *
     * @param frameId Frame identifier
     * @param targetPanelName Target panel (STAGING to hide)
     */
    public void route(FrameId frameId, PanelName targetPanelName) {
        route(frameId, targetPanelName, true);
    }

    /**
     * Route a frame to a panel.
     * Moves frame from current panel (or staging) to target panel.
     *
     * @param frameId Frame identifier
     * @param targetPanelName Target panel (STAGING to hide)
     * @param persist If true, saves location to settings. Use false during restoration.
     */
    public void route(FrameId frameId, PanelName targetPanelName, boolean persist) {
        if (targetPanelName == null || targetPanelName == PanelName.STAGING) {
            hide(frameId, persist);
            return;
        }

        ContentFrame frame = getFrame(frameId);
        if (frame == null) {
            log.warn("Unknown frame: {}", frameId);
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
                         targetPanelName, refitted, frameId);
                targetPanelName = refitted;
                targetPanel = layout.getPanel(targetPanelName);
            }
            if (targetPanel == null) {
                log.debug("Panel {} not available, hiding frame {}", targetPanelName, frameId);
                hide(frameId, persist);
                return;
            }
        }

        DSPanel oldPanel = frame.getPanel();
        if (oldPanel == targetPanel) {
            return; // Already there
        }

        // Remove from old panel's tabs
        oldPanel.removeFrame(frameId);

        // Move to new panel
        frame.moveTo(targetPanel);
        CTabItem tabItem = frame.getTabItem();

        // Select and activate
        targetPanel.setSelection(tabItem);
        activate(frameId);

        log.trace("Routed frame {} to panel {}", frameId, targetPanelName);
    }

    /**
     * Hide a frame (user action - persists immediately).
     */
    public void hide(FrameId frameId) {
        hide(frameId, true);
    }

    /**
     * Hide a frame (move to staging).
     * Sets frame state to STAGING.
     *
     * @param frameId Frame identifier
     * @param persist If true, saves state to settings. Use false during restoration.
     */
    public void hide(FrameId frameId, boolean persist) {
        ContentFrame frame = getFrame(frameId);
        if (frame == null || frame.getPanel() == staging) {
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

    // =========================================================================
    // Pinned Frame Persistence
    // =========================================================================

    /**
     * Persist a frame's pinned state - no-op at runtime.
     * Pinned frames are saved in batch on shutdown via collectPinnedFrames().
     */
    public void persistPinnedState(ContentFrame frame) {
        // No-op at runtime - batch save on shutdown
    }

    /**
     * Restore pinned frames from saved settings.
     * Called by SubappManager.restoreFrames() on normal (non-fresh) start.
     *
     * @param settings PinnedFramesSettings loaded from SQLite
     */
    public void restorePinnedFrames(PinnedFramesSettings settings) {

        // Sort by panel then tabIndex for proper restoration order
        List<PinnedFrameRow> sorted = new ArrayList<>(settings.getRows());
        sorted.sort((a, b) -> {
            int cmp = String.valueOf(a.getPanel()).compareTo(String.valueOf(b.getPanel()));
            if (cmp != 0) return cmp;
            return Integer.compare(a.getTabIndex(), b.getTabIndex());
        });

        SubappManager sm = this.getApp().getSubappManager();
        List<PinnedFrameRow> toRemove = new ArrayList<>();

        for (PinnedFrameRow rec : sorted) {
            // Get FrameId directly from row
            FrameId frameId = rec.getFrameId();
            if (frameId == null) {
                toRemove.add(rec);
                log.warn("Row has null FrameId, skipping");
                continue;
            }

            // Find owning subapp
            Subapp subapp = sm.getSubapp(frameId.getSubappClass());
            if (subapp == null) {
                // Subapp disabled - mark for removal
                toRemove.add(rec);
                log.debug("Will remove pinned_frame record for disabled subapp: {}", frameId);
                continue;
            }

            // Ask subapp to recreate the frame
            ContentFrame frame = subapp.createFrameFromId(frameId);
            if (frame == null) {
                toRemove.add(rec);
                log.debug("Subapp could not recreate frame: {}", frameId);
                continue;
            }

            // Register and restore pinned state
            register(frame);
            frame.restorePinnedState(true);

            // Route to saved panel
            PanelName panel = rec.getPanel();
            route(frameId, panel, false);  // false = don't persist during restore

            log.debug("Restored pinned frame: {} to {}", frameId, panel);
        }

        // Remove orphan records
        settings.getRows().removeAll(toRemove);

        log.info("Restored {} pinned frames", sorted.size() - toRemove.size());

    }

    /**
     * Collect all currently pinned frames into the settings object.
     * Called on shutdown before save.
     *
     * @param target PinnedFramesSettings to populate
     */
    public void collectPinnedFrames(PinnedFramesSettings target) {
        List<PinnedFrameRow> rows = new ArrayList<>();

        for (ContentFrame frame : getAllFrames()) {
            if (frame.isPinned()) {
                FrameId frameId = frame.getId();
                PanelName panel = getLocation(frameId);
                if (panel != PanelName.STAGING) {
                    int tabIndex = getTabIndex(frame);
                    PinnedFrameRow row = new PinnedFrameRow();
                    row.setFrameId(frameId);
                    row.setPanel(panel);
                    row.setTabIndex(tabIndex);
                    rows.add(row);
                }
            }
        }

        target.setRows(rows);
        log.debug("Collected {} pinned frames for saving", rows.size());
    }

    /**
     * Get the tab index of a frame within its panel.
     */
    private int getTabIndex(ContentFrame frame) {
        DSPanel panel = frame.getPanel();
        if (panel == staging) {
            return 0;
        }

        CTabItem tabItem = frame.getTabItem();
        CTabItem[] items = panel.getItems();
        for (int i = 0; i < items.length; i++) {
            if (items[i] == tabItem) {
                return i;
            }
        }

        return 0;
    }

    // =========================================================================
    // Selected Tab Persistence
    // =========================================================================

    /**
     * Collect currently selected tabs for each panel.
     * Called on shutdown before save.
     *
     * @param target SelectedTabsSettings to populate
     */
    public void collectSelectedTabs(SelectedTabsSettings target) {
        target.clear();

        for (PanelName panelName : layout.getAvailablePanels()) {
            DSPanel panel = layout.getPanel(panelName);
            if (panel == null) continue;

            CTabItem selected = panel.getSelection();
            if (selected == null) continue;

            FrameId frameId = (FrameId) selected.getData("frameId");
            if (frameId != null) {
                target.set(panelName, frameId.toString());
            }
        }

        log.debug("Collected selected tabs for {} panels", target.getRows().size());
    }

    /**
     * Restore selected tabs from saved settings.
     * Called after frames are routed to panels.
     *
     * @param settings SelectedTabsSettings loaded from SQLite
     */
    public void restoreSelectedTabs(SelectedTabsSettings settings) {
        for (SelectedTabRow row : settings.getRows()) {
            PanelName panelName = row.getPanelName();
            String frameIdStr = row.getSelectedFrameId();

            DSPanel panel = layout.getPanel(panelName);
            if (panel == null) continue;

            // Find tab with matching frameId
            for (CTabItem item : panel.getItems()) {
                FrameId fid = (FrameId) item.getData("frameId");
                if (fid != null && fid.toString().equals(frameIdStr)) {
                    panel.setSelection(item);
                    log.trace("Restored selection in {}: {}", panelName, frameIdStr);
                    break;
                }
            }
        }

        log.debug("Restored selected tabs from {} records", settings.getRows().size());
    }

    // =========================================================================
    // Initial Routing
    // =========================================================================

    /**
     * Route all frames for initial display.
     * No persistence - uses default panels.
     */
    public void routeAllOnLayoutCreateOrChange(DSLayout layout, LayoutName layoutName) {
        log.debug("Routing all frames for layout: {}", layoutName.displayName());

        // Get all frames from staging (where they start)
        List<ContentFrame> framesToRoute = new ArrayList<>(staging.getFrames());

        for (ContentFrame frame : framesToRoute) {
            // Use default panel, refit if necessary
            PanelName targetPanel = frame.getDefaultPanel();
            if (layout != null) {
                targetPanel = layout.refit(targetPanel);
            }

            if (targetPanel != null && targetPanel != PanelName.STAGING) {
                route(frame.getId(), targetPanel, false);
            }
        }

        // Select first tab in each panel
        for (PanelName panelName : layout.getAvailablePanels()) {
            DSPanel panel = layout.getPanel(panelName);
            if (panel != null && panel.getItemCount() > 0) {
                panel.setSelection(0);
            }
        }
    }

    // =========================================================================
    // Layout Switching
    // =========================================================================

    /**
     * Factory method to create a layout by name.
     * Subclasses can override to use custom layouts.
     */
/*
    protected DSLayout createLayout(LayoutName name, Composite parent) {
        return switch (name) {
            case EMPTY -> new EmptyLayout(parent);
            case CENTER_LOG -> new CenterLogLayout(parent);
            case THREE_PANEL -> new ThreePanelLayout(parent);
            case FIVE_PANEL -> new FivePanelLayout(parent);
            case SEVEN_PANEL -> new SevenPanelLayout(parent);
        };
    }
*/

    protected Composite getContentArea() {
        throw new RuntimeException();
    }

    /**
     * Create the layout. Reads active layout from settings.
     * Also registers frames and routes them to panels.
     */
    protected DSLayout createLayout(LayoutName name) {

        Composite contentArea = getContentArea();

        DSLayout layout = switch (name) {
            case EMPTY -> new EmptyLayout(contentArea, this.getApp());
            case CENTER_LOG -> new CenterLogLayout(contentArea, this.getApp());
            case THREE_PANEL -> new ThreePanelLayout(contentArea, this.getApp());
            case FIVE_PANEL -> new FivePanelLayout(contentArea, this.getApp());
            case SEVEN_PANEL -> new SevenPanelLayout(contentArea, this.getApp());
        };

        layout.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Load persisted weights and build UI
        AppSettings2.load(layout);
        layout.initialize();

        contentArea.layout(true);

        // Route frames to initial panels
        //this.getApp().routeAllOnLayoutCreateOrChange(layout, layoutName);

        // Apply global font to all frames
        //notifyGlobalFontChanged(this.getApp().getAppFont());

        log.debug("Layout created: {}", layout.getLayoutName());

        return layout;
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
        activeFrameId = null;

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
                route(f.getId(), target);
            }
        }

        log.debug("Layout switched: {} panels captured, frames rerouted", snapshot.size());
    }

    /**
     * Save current layout to settings.
     * Call this after switchLayout() when the user explicitly changes layout.
     * Do NOT call when restoring layout from settings.
     * Note: Settings are persisted on app exit, not immediately.
     */
    public void saveCurrentLayout() {
        this.getApp().getDefaultSubappSettings().setCurrentLayout(layout.getLayoutName());
    }

    /**
     * Restore layout from settings.
     * Called from initPostUi() after SubappManager loads settings.
     * T
     */
    public void restoreLayout() {
        LayoutName savedLayout = this.getApp().getDefaultSubappSettings().getCurrentLayout();

        if (savedLayout != layout.getLayoutName()) {
            switchLayout(savedLayout);
            log.info("Restored layout: {}", savedLayout);
        }
    }

    // =========================================================================
    // Activation
    // =========================================================================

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

    // =========================================================================
    // Font Change Notification
    // =========================================================================

    /**
     * Notify all frames that the global font has changed.
     */
    public void notifyGlobalFontChanged(Font font) {
    }

    /**
     * Notify all frames that the chat input font has changed.
     */

    // =========================================================================
    // Tab Order
    // =========================================================================

    /**
     * Set tab order for frames in a panel.
     * Called after drag-drop reordering.
     */
    public void setTabOrder(PanelName panelName, List<FrameId> frameIds) {
        if (layout == null) return;

        DSPanel panel = layout.getPanel(panelName);
        if (panel == null) return;

        panel.setTabOrder(frameIds);

        log.debug("Tab order updated for panel {}: {}", panelName, frameIds);
    }

    // =========================================================================
    // Frame Removal (for subapp support)
    // =========================================================================

    /**
     * Remove a frame completely (dispose and remove from tracking).
     * Called by SubappManager after saving state.
     */
    public void removeFrame(ContentFrame frame) {
        FrameId frameId = frame.getId();

        // Deactivate if active
        if (frameId.equals(activeFrameId)) {
            activeFrameId = null;
        }

        // Remove from panel
        DSPanel panel = frame.getPanel();
        if (panel != null) {
            panel.removeFrame(frameId);
        }

        // Dispose
        if (!frame.isDisposed()) {
            frame.dispose();
        }

        log.debug("Removed frame: {}", frameId);
    }

    /**
     * Close a frame. For subapp frames, handles cleanup.
     */
    public void closeFrame(ContentFrame frame) {
        removeFrame(frame);
    }

    /**
     * Get the panel containing a frame.
     *
     * @return Panel name, or STAGING if hidden
     */
    public PanelName getFramePanel(ContentFrame frame) {
        return getLocation(frame.getId());
    }

    /**
     * Count frames belonging to a specific subapp.
     */
    public int getInstanceCount(Class<? extends Subapp> subappClass) {
        int count = 0;
        for (ContentFrame frame : getAllFrames()) {
            if (frame.getId().getSubappClass().equals(subappClass)) {
                count++;
            }
        }
        return count;
    }

    // =========================================================================
    // File Selection Notification (for QuickView integration)
    // =========================================================================

    public void addFileSelectionListener(FileSelectionListener listener) {
        if (listener != null && !fileSelectionListeners.contains(listener)) {
            fileSelectionListeners.add(listener);
            log.trace("Added file selection listener: {}", listener.getClass().getSimpleName());
        }
    }

    public void removeFileSelectionListener(FileSelectionListener listener) {
        if (listener != null) {
            fileSelectionListeners.remove(listener);
            log.debug("Removed file selection listener: {}", listener.getClass().getSimpleName());
        }
    }

    public void notifyFileSelected(Path path) {
        log.trace("Notifying {} listeners of file selection: {}", fileSelectionListeners.size(), path);
        for (FileSelectionListener listener : fileSelectionListeners) {
            try {
                listener.onFileSelectionChanged(path);
            } catch (Exception e) {
                log.error("Error notifying file selection listener: {}", e.getMessage(), e);
            }
        }
    }

    // =========================================================================
    // Access
    // =========================================================================

    /**
     * Get the staging panel.
     * Used as parent for frame construction.
     */
    public Composite getStaging() {
        return staging;
    }

    public DSLayout getLayout() {
        return layout;
    }

}
