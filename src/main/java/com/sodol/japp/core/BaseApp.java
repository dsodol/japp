package com.sodol.japp.core;

import com.sodol.japp.core.cfg.DS_ORM;
import com.sodol.japp.core.cfg.DS_ORM_POLY;
import com.sodol.japp.core.cfg.DS_SingleRowCfg;
import com.sodol.japp.core.layouts.*;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class BaseApp extends BaseApp_GUI_Foundation implements DS_SingleRowCfg, App {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @DS_ORM
    @DS_ORM_POLY(args = {"contentArea"})
    protected DSLayout layout;

    private Combo layoutCombo;

    private DSPanel staging;

    protected List<String> subappClasses;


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
        return null;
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


}
