package com.sodol.japp.core.layouts;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sodol.japp.core.App;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.core.DSPanel;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.core.swt.DS_SashForm;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Event;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Abstract base class for layouts.
 *
 * <p>Each layout subclass implements {@code DS_SingleRowSettings} and persists
 * its own weight fields using {@code @DS_ORM} annotations. The layout IS the settings.
 *
 * <h2>Lifecycle</h2>
 * <pre>{@code
 * // 1. Create layout (fields have defaults)
 * DSLayout layout = new ThreePanelLayout(parent, app);
 *
 * // 2. Load persisted values into fields
 * AppSettings2.load(layout);
 *
 * // 3. Build UI using loaded values
 * layout.initialize();
 *
 * // 4. On splitter drag / app close
 * layout.saveWeights();
 * AppSettings2.save(layout);
 * }</pre>
 *
 * <h2>Note on ORM</h2>
 * <p>The protected fields {@code app} and {@code panels} are NOT persisted because
 * layout subclasses use {@code @DS_ORM} annotations, which switches the ORM to
 * annotation-based scanning. Only fields with {@code @DS_ORM} are persisted.
 */
public abstract class DSLayout extends DS_SashForm implements DS_SingleRowCfg {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected final Map<PanelName, DSPanel> panels = new EnumMap<>(PanelName.class);

    // updated on SWT.Activate and SWT.Deactivate. Current assumption its called
    // after any child control gets focus
    protected boolean isActive;
    protected DSPanel activePanel;

    protected Runnable activeFrameListener;

    /**
     * Create a layout.
     *
     * <p>After construction, call {@code AppSettings2.load(this)} to populate
     * persisted weight fields, then call {@code initialize()} to build the UI.
     *
     * @param parent      Parent composite (the content area)
     * @param orientation SWT.HORIZONTAL or SWT.VERTICAL
     */
    public DSLayout(Composite parent, int orientation) {
        super(parent, orientation);
        //this.app = app;
        setSashWidth(5);
        // Don't call createPanels() here - wait for initialize() after load

        addListener(SWT.Activate, event -> onActivate(event));
        addListener(SWT.Deactivate, event -> onDeactivate(event));
    }

    private void onDeactivate(Event event) {
        log.trace("FCSS");
        // Capture before clearing isActive: getActiveFrame() returns null once inactive,
        // and the frame losing focus must still be told to leave ACTIVE_FOCUS.
        ContentFrame frame = getActiveFrame();
        this.isActive = false;

        if (frame != null) {
            frame.doUpdateFrameState();
        }

        if (activeFrameListener != null) {
            activeFrameListener.run();
        }
    }

    private void onActivate(Event event) {
        log.trace("FCSS");
        this.isActive = true;

        ContentFrame frame = getActiveFrame();
        if (frame != null) {
            frame.doUpdateFrameState();
        }

        if (activeFrameListener != null) {
            activeFrameListener.run();
        }
    }

    /**
     * Initialize the layout UI.
     *
     * <p>Called after {@code AppSettings2.load(this)} populates the weight fields.
     * Creates panels and applies the loaded weights.
     */
    public void initialize() {
        createPanels();
    }

    /**
     * Create the panels for this layout.
     * Subclasses populate the panels Map and apply weights from their fields.
     */
    protected abstract void createPanels();

    /**
     * Capture current splitter weights back into fields.
     *
     * <p>Called on splitter drag or before app close. Subclasses read their
     * sash weights and update their {@code @DS_ORM} fields.
     */
    public abstract void saveWeights();

    /**
     * Get a panel by name.
     *
     * @return Panel or null if not in this layout
     */
    public DSPanel getPanel(PanelName name) {
        return panels.get(name);
    }

    /**
     * Get names of panels available in this layout.
     */
    public abstract PanelName[] getAvailablePanels();

    /**
     * Get the application.
     */
    //public App getApp() {
    //    return app;
    //}

    /**
     * Get the layout identifier.
     */
    public abstract LayoutName getLayoutName();

    /**
     * Map a panel name to this layout's panels.
     * Used when content frames need to be rerouted after a layout switch.
     *
     * @param source Panel name from another layout
     * @return Panel name in this layout, or STAGING if no suitable panel
     */
    public PanelName refit(PanelName source) {
        // 1. Same - exact panel exists
        if (panels.containsKey(source)) {
            return source;
        }

        // 2. Same prefix - parse from enum name
        String prefix = source.name().split("_")[0];
        for (PanelName pn : panels.keySet()) {
            if (pn.name().startsWith(prefix)) {
                return pn;
            }
        }

        // 3. First available panel
        if (!panels.isEmpty()) {
            return panels.keySet().iterator().next();
        }

        // 4. No panels - staging
        return PanelName.STAGING;
    }

    /**
     * Allow subclassing of SashForm.
     */
    @Override
    protected void checkSubclass() {
        // Allow subclassing
    }

    @Override
    public ObjectNode saveToNode() {
        saveWeights();
        return DS_SingleRowCfg.super.saveToNode();
    }

    public boolean isActive() {
        return isActive;
    }

/*
    public DSPanel getActivePanel() {
        return activePanel;
    }
*/

    public void setActivePanel(DSPanel activePanel) {
        if (activePanel == this.activePanel) {
            return;
        }
        log.trace("FCSS {}", activePanel);

        ContentFrame oldActiveFrame = getActiveFrame();

        this.activePanel = activePanel;

        if (oldActiveFrame != null) {
            oldActiveFrame.doUpdateFrameState();
        }

        ContentFrame frame = getActiveFrame();
        if (frame != null) {
            frame.doUpdateFrameState();
        }

        onPanelActiveFrameChange(activePanel);
    }

    public ContentFrame getActiveFrame() {
        if (!isActive) {
            return null;
        }
        if (activePanel == null) {
            return null;
        }
        return activePanel.getActiveFrame();
    }

    public void onPanelActiveFrameChange(DSPanel dsPanel) {
        if (isActive && activeFrameListener != null && dsPanel == activePanel) {
            activeFrameListener.run();
        }
    }

    public void setActiveFrameListener(Runnable activeFrameListener) {
        this.activeFrameListener = activeFrameListener;
    }
}
