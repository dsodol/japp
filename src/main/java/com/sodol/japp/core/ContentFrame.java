package com.sodol.japp.core;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.cfg.AppCfgJson;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.ui.dialogs.UnsavedChangesDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.CTabItem;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.function.Consumer;

/**
 * Abstract base class for content frames that live as tabs in panels.
 * <p>
 * ContentFrame extends Composite directly - the frame IS its own container.
 * This eliminates the need for a separate mainComposite field.
 * <p>
 * Frames know their parent panel and tab item, enabling them to:
 * - Set tab icon dynamically
 * - Change tab title (e.g., mark as dirty)
 * - Veto close attempts (e.g., prompt to save)
 * <p>
 * Lifecycle States (see FrameState enum):
 * - STAGING: Frame hidden in staging panel
 * - ROUTED_BACKGROUND: Routed to panel but not selected tab
 * - ROUTED_VISIBLE: Tab selected, content visible
 * - DISPOSED: Frame destroyed
 * <p>
 * Frames receive onFrameStateChanged() callbacks on state transitions.
 */
public abstract class ContentFrame extends Composite {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected DSPanel panel;
    protected CTabItem tabItem;
    protected Image tabIcon;  // Icon for this frame's tab (persists across re-routing)
    protected boolean pinned;  // Pinned frames are restored on restart
    protected final Subapp ownerSubapp;  // The subapp that owns this frame
    protected FrameState frameState = FrameState.STAGING;  // Current lifecycle state

    /**
     * Create a content frame.
     * Uses this.getApp().getStaging() as parent automatically.
     *
     * @param owner The subapp that owns this frame (required, non-null)
     */

    protected ContentFrame(Subapp owner) {
        super(owner.getApp().getStaging(), SWT.NONE);
        this.panel = (DSPanel) getParent();
        this.ownerSubapp = owner;
        owner.addFrame(this);
        owner.getApp().getStaging().addFrame(this);
        addListener(SWT.Activate, event -> onActivate2(event));
        addListener(SWT.Deactivate, event -> onDeactivate2(event));

    }

    private void onDeactivate2(Event event) {
        // keep commented.
        // the active frame on the panel is the last activated
        //panel.setActiveFrame(null);
    }

    private void onActivate2(Event event) {
        panel.setActiveFrame(this);
    }

    /**
     * Get the subapp that owns this frame.
     */
    public Subapp getOwnerSubapp() {
        return ownerSubapp;
    }

    // =========================================================================
    // Panel Movement (package-private, called by FrameManager)
    // =========================================================================

    /**
     * Move this frame to a new panel.
     * Called by FrameManager during routing.
     * Subclasses can override to react to visibility changes.
     */
    protected void moveTo(DSPanel newPanel) {
        DSPanel oldPanel = panel;

        this.panel = newPanel;
        setParent(newPanel);

        oldPanel.removeFrame(this);
        newPanel.addFrame(this);
    }

    /**
     * Set the tab item for this frame.
     * Called by DSPanel when adding the frame as a tab.
     */
    void setTabItem(CTabItem item) {
        this.tabItem = item;
        // Apply icon (frame may be re-routed, so always apply)
        if (tabIcon != null) {
            item.setImage(tabIcon);
        }
        // Apply pin indicator
        updateTabText();
    }

    // =========================================================================
    // Tab Control (public, for frames to use)
    // =========================================================================

    /**
     * Set the tab icon.
     * Call this to display an icon next to the tab title.
     * Icon is stored and applied to current/future tabItems.
     */
    public void setTabIcon(Image icon) {
        this.tabIcon = icon;
        if (tabItem != null) {
            tabItem.setImage(icon);
        }
    }

    /**
     * Set the tab title dynamically.
     * Useful for marking dirty state (e.g., "*Document.txt").
     */
    public void setTabTitle(String title) {
        if (tabItem != null) {
            tabItem.setText(title);
        }
    }

    // =========================================================================
    // Pinning
    // =========================================================================

    /**
     * Check if this frame is pinned.
     * Pinned frames are restored on app restart.
     */
    public boolean isPinned() {
        return pinned;
    }

    /**
     * Set the pinned state.
     * Pinned frames are restored on app restart.
     * Persists the change to settings via FrameManager.
     */
    public void setPinned(boolean pinned) {
        log.debug("setPinned: {} -> {} for {}", this.pinned, pinned, this);
        this.pinned = pinned;
        updateTabText();
    }

    /**
     * Restore pinned state from settings.
     * Called during startup - does NOT trigger persistence.
     * Use this instead of setPinned() when restoring saved state.
     */
    public void restorePinnedState(boolean pinned) {
        this.pinned = pinned;
        updateTabText();
    }

    /**
     * Update tab text. Pin state is indicated by icon, not text prefix.
     */
    protected void updateTabText() {
        if (tabItem != null) {
            tabItem.setText(getTitle());
        }
    }

    // =========================================================================
    // Close Veto
    // =========================================================================

    /**
     * Check if this frame can be closed.
     * Override to prompt for unsaved changes.
     *
     * @return true if close is allowed, false to veto
     */
    public boolean canClose() {
        if (this instanceof EditableFrame ef && ef.isDirty()) {
            UnsavedChangesDialog dialog = new UnsavedChangesDialog(
                    getShell(),
                    getTitle().replace("*", "")
            );
            UnsavedChangesDialog.Result result = dialog.open();

            switch (result) {
                case CANCEL:
                    return false;
                case DISCARD:
                    return true;
                case SAVE:
                    ef.save(() -> {});
                    return !ef.isDirty();
            }
        }
        return true;
    }

    /**
     * Handle a close request.
     * Called when user clicks X on unpinned tab (after canClose() returns true).
     * SingletonFrame hides; subapp instances notify subapp and dispose.
     */
    public void handleCloseRequest() {
        getOwnerSubapp().onFrameClosed(this);
        this.getApp().removeFrame(this);
    }

    /**
     * Called before app exit to handle unsaved changes.
     * <p>
     * For frames implementing EditableFrame: shows Save/Discard/Cancel dialog.
     * - Save: calls save(), then continues exit
     * - Discard: reverts to saved state, continues exit (frame stays in list for pinned save)
     * - Cancel: vetoes exit
     * <p>
     * For other frames: allows exit immediately.
     * <p>
     * Subclasses can override for custom behavior, but must call callback exactly once.
     *
     * @param callback Call with true to allow exit, false to veto
     */
    public void prepareForExit(Consumer<Boolean> callback) {
        if (this instanceof EditableFrame ef && ef.isDirty()) {
            UnsavedChangesDialog dialog = new UnsavedChangesDialog(
                    getShell(),
                    getTitle().replace("*", "")
            );

            UnsavedChangesDialog.Result result = dialog.open();

            switch (result) {
                case CANCEL -> callback.accept(false);
                case DISCARD -> {
                    ef.revertToSaved();
                    callback.accept(true);
                }
                case SAVE -> ef.save(new Runnable() {
                    @Override
                    public void run() {
                        callback.accept(!ef.isDirty());
                    }
                });
            }
        } else {
            callback.accept(true);
        }
    }

    /**
     * Close this frame completely: notify subapp, remove from panel, dispose.
     * Use this instead of dispose() when closing a frame from code.
     * <p>
     * SingletonFrame overrides to hide instead of dispose.
     */
    public void close() {
        ownerSubapp.onFrameClosed(this);
        getApp().removeFrame(this);
        dispose();
    }

    // =========================================================================
    // Access
    // =========================================================================

    /**
     * Get the panel this frame is currently in.
     * May be the staging panel (hidden) or a visible layout panel.
     */
    public DSPanel getPanel() {
        return panel;
    }

    /**
     * Get the tab item for this frame.
     * May be null if frame is in staging (hidden).
     */
    public CTabItem getTabItem() {
        return tabItem;
    }

    /**
     * Get the current lifecycle state of this frame.
     */
    public FrameState getFrameState() {
        return frameState;
    }

    /**
     * Set the frame state. Called by FrameManager on state transitions.
     * Triggers onFrameStateChanged() callback if state actually changes.
     */
    protected void setFrameState(FrameState newState) {
        if (frameState == newState)
            return;
        FrameState oldState = frameState;
        frameState = newState;
        onFrameStateChanged(new FrameStateTransition(oldState, newState));
    }

    // =========================================================================
    // Identity
    // =========================================================================

    /**
     * Get the persistence suffix as a JSON object.
     *
     * <p>Default implementation: if frame implements DS_Cfg, returns its
     * serialized @DS_ORM fields. Otherwise returns empty {}.
     *
     * <p>Frames that implement DS_SingleRowCfg get automatic serialization.
     * Frames with custom needs can override to return any JSON structure.
     *
     * <p>The suffix is never null. Combined with the frame's class, this
     * uniquely identifies the frame for persistence.
     * <p>
     * see com.sodol.japp.core.BaseApp#savePinnedFrames()
     *
     * @return JSON object containing frame identity and/or configuration
     */
    public ObjectNode getPersistenceSuffix() {
        if (this instanceof DS_Cfg cfg) {
            return cfg.saveToNode();
        }
        return AppCfgJson.createEmptyNode();
    }

    /**
     * Load this frame's state from a persistence suffix.
     * Called during frame restoration.
     *
     * @param suffix JSON object containing frame state
     */
    public void loadPersistenceSuffix(ObjectNode suffix) {
        if (this instanceof DS_Cfg cfg && suffix != null) {
            cfg.loadFromNode(suffix, null);
        }
    }

    /**
     * Get the display title for this frame (shown in tab).
     */
    public String getTitle() {
        return this.getClass().getSimpleName();
    }

    /**
     * Get the default panel for first-time routing.
     * Override to make frame visible on first run.
     */
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    /**
     * Create the frame's UI content.
     * Called after construction and configuration.
     * Use 'this' as the parent for child controls.
     * <p>
     * Example:
     * setLayout(new GridLayout());
     * new Text(this, SWT.BORDER);
     */
    public abstract void createContent();

    // =========================================================================
    // Lifecycle (override as needed)
    // =========================================================================

    /**
     * Called when the frame's lifecycle state changes.
     * Override to react to state transitions.
     * <p>
     * Key states:
     * - ROUTED_FOREGROUND: Tab selected, content visible. Start watchers, refresh content.
     * - ACTIVE_FOCUS: App-wide focus. Grab menu handlers (Save, Undo, etc.).
     * <p>
     * Common patterns:
     * <pre>
     * // Visibility-based (idempotent actions)
     * if (t.isVisible()) {
     *     refresh();
     * }
     *
     * // Transition-based (start/stop resources)
     * if (t.becameVisible()) {
     *     startWatcher();
     * }
     * if (t.becameHidden()) {
     *     stopWatcher();
     * }
     *
     * // Focus-based (menu ownership)
     * if (t.gainedFocus()) {
     *     app.getMenu().setSaveHandler(this::save);
     * } else if (t.lostFocus()) {
     *     app.getMenu().setSaveHandler(null);
     * }
     * </pre>
     *
     * @param t The state transition with pre-computed visibility flags
     */
    public void onFrameStateChanged(FrameStateTransition t) {
        // Default: no-op
    }

    /**
     * Compute the correct frame state from actual conditions and apply it.
     * Checks: staging, focus ancestry, tab visibility.
     * Only fires onFrameStateChanged() if the state actually changes.
     */

    public void doUpdateFrameState() {
        if (isDisposed()) return;

        FrameState correct;
        if (panel.getName() == PanelName.STAGING) {
            correct = FrameState.STAGING;
        } else if (panel.isFrameVisible(this)) {
            correct = FrameState.ROUTED_FOREGROUND;
        } else {
            correct = FrameState.ROUTED_BACKGROUND;
        }

        if (panel.dsLayout != null && this == panel.dsLayout.getActiveFrame()) {
            correct = FrameState.ACTIVE_FOCUS;
        }

        if (correct == frameState) return;

        log.trace("FCSS {} oldState: {} -> newState: {}", this, frameState, correct);

        FrameState oldState = frameState;
        frameState = correct;
        onFrameStateChanged(new FrameStateTransition(oldState, correct));

/*
    else if (isFocusAncestor()) {
            correct = FrameState.ACTIVE_FOCUS;
        }
*/

    }


    /**
     * Check if the currently focused control is inside this frame.
     * Walks the parent chain of the focused control looking for this composite.
     */
    private boolean isFocusAncestor() {
        Control focused = getDisplay().getFocusControl();
        while (focused != null) {
            if (focused == this) return true;
            focused = focused.getParent();
        }
        return false;
    }

    /**
     * Called when app configuration changes (fonts, etc.).
     * Override to update controls. Read current config from getApp().
     */
    public void onAppConfigChanged() {
    }

    /**
     * Save inner UI settings (splitter weights, column widths, scroll positions, etc).
     * Called on app exit. Override to persist frame-specific UI state.
     */
    public void saveInnerUISettings() {
        // Default: no-op
    }

    // =========================================================================
    // Defaults (override as needed)
    // =========================================================================

    /**
     * Whether this frame's location should be persisted.
     * Default is true. Demo frames may override to return false.
     */
    public boolean persistLocation() {
        return true;
    }

    /**
     * Whether this frame accepts snippet insertion.
     * Default is false. Override to return true if frame has text input.
     */
    public boolean acceptsSnippets() {
        return false;
    }

    /**
     * Insert snippet text at cursor position.
     * Only called if acceptsSnippets() returns true.
     */
    public void insertSnippet(String text) {
    }

    // =========================================================================
    // SWT Override
    // =========================================================================

    /**
     * Allow subclassing of Composite.
     */
    @Override
    protected void checkSubclass() {
        // Allow subclassing
    }

    public App getApp() {
        return ownerSubapp.getApp();
    }

    public int getTabIndex() {
        if (panel == ownerSubapp.getApp().getStaging()) {
            return 0;
        }

        CTabItem tabItem = this.getTabItem();
        CTabItem[] items = panel.getItems();
        for (int i = 0; i < items.length; i++) {
            if (items[i] == tabItem) {
                return i;
            }
        }

        return 0;
    }

    @Override
    public String toString() {
        return getClass().getSimpleName() + "{" +
                frameState +
                '}';
    }
}
