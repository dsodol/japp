package com.sodol.dscw.options_dlg;

import com.sodol.dscw.*;
import com.sodol.dscw.layouts.LayoutName;
import com.sodol.dscw.ui.dstable.DSColumn;
import com.sodol.dscw.ui.dstable.DSColumnType;
import com.sodol.dscw.ui.dstable.DSTable;
import com.sodol.dscw.ui.dstable.DSTableModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.TabFolder;
import org.eclipse.swt.widgets.TabItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Layouts page for the Options dialog.
 * Uses DSTable for frame-to-panel mapping with inline combo editing.
 */
public class LayoutsPage {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private enum Col { FRAME, PANEL }

    private final App app;
    private Composite composite;
    private Combo layoutCombo;
    private DSTable<FrameMappingRow> dsTable;

    private LayoutName selectedLayout;
    private LayoutName originalLayout;
    private final List<FrameMappingRow> frameMappings = new ArrayList<>();

    public LayoutsPage(App app) {
        this.app = app;
    }

    public App getApp() {
        return app;
    }

    /**
     * Create the Layouts tab content.
     */
    public void createContent(TabFolder tabFolder) {
        TabItem tabItem = new TabItem(tabFolder, SWT.NONE);
        tabItem.setText("Layouts");

        composite = new Composite(tabFolder, SWT.NONE);
        composite.setLayout(new GridLayout(2, false));
        tabItem.setControl(composite);

        // Layout selection
        Label layoutLabel = new Label(composite, SWT.NONE);
        layoutLabel.setText("Active Layout:");

        layoutCombo = new Combo(composite, SWT.READ_ONLY);
        layoutCombo.setLayoutData(new GridData(200, SWT.DEFAULT));

        // Populate with layout names
        LayoutName[] layouts = LayoutName.values();
        String[] displayNames = new String[layouts.length];
        for (int i = 0; i < layouts.length; i++) {
            displayNames[i] = layouts[i].displayName();
        }
        layoutCombo.setItems(displayNames);

        // Select current layout
        originalLayout = this.getApp().getFrameManager().getLayout().getLayoutName();
        selectedLayout = originalLayout;
        for (int i = 0; i < layouts.length; i++) {
            if (layouts[i] == selectedLayout) {
                layoutCombo.select(i);
                break;
            }
        }

        // Track layout changes
        layoutCombo.addListener(SWT.Selection, e -> {
            int idx = layoutCombo.getSelectionIndex();
            if (idx >= 0 && idx < layouts.length) {
                LayoutName newLayout = layouts[idx];
                if (newLayout != selectedLayout) {
                    selectedLayout = newLayout;
                    updateAvailablePanels();
                }
            }
        });

        // Separator
        Label sep = new Label(composite, SWT.SEPARATOR | SWT.HORIZONTAL);
        GridData sepData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        sepData.horizontalSpan = 2;
        sep.setLayoutData(sepData);

        // Content Frames section
        Label framesLabel = new Label(composite, SWT.NONE);
        framesLabel.setText("Content Frames:");
        GridData framesLabelData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        framesLabelData.horizontalSpan = 2;
        framesLabel.setLayoutData(framesLabelData);

        // Populate data
        populateFrameMappings();

        // Create DSTable
        createDSTable();
    }

    /**
     * Populate frame mappings from FrameManager.
     */
    private void populateFrameMappings() {
        frameMappings.clear();
        FrameManager fm = app.getFrameManager();
        if (fm == null) return;

        for (ContentFrame frame : fm.getAllFrames()) {
            PanelName panel = fm.getLocation(frame.getId());
            frameMappings.add(new FrameMappingRow(
                frame.getId(), frame.getTitle(), panel));
        }

        // Sort by title
        frameMappings.sort(Comparator.comparing(
            FrameMappingRow::getFrameTitle, String.CASE_INSENSITIVE_ORDER));
    }

    /**
     * Create DSTable with combo editor for Panel column.
     */
    private void createDSTable() {
        dsTable = new DSTable<>(composite, SWT.BORDER);
        GridData tableData = new GridData(SWT.FILL, SWT.FILL, true, true);
        tableData.horizontalSpan = 2;
        tableData.heightHint = 200;
        dsTable.setLayoutData(tableData);

        // Define columns
        dsTable.addColumn(new DSColumn(Col.FRAME, "Frame", DSColumnType.TEXT, 200, false, null, null));
        dsTable.addColumn(new DSColumn(Col.PANEL, "Panel", DSColumnType.COMBO, 150, true, getAvailablePanelDisplayNames(), null));

        // Set model
        dsTable.setModel(new DSTableModel<>() {
            @Override
            public List<FrameMappingRow> getItems() {
                return frameMappings;
            }

            @Override
            public Object getValue(FrameMappingRow row, Enum<?> column) {
                return switch ((Col) column) {
                    case FRAME -> row.getFrameTitle();
                    case PANEL -> getPanelDisplayName(row.getPanel());
                };
            }

            @Override
            public void setValue(FrameMappingRow row, Enum<?> column, Object value) {
                if (column == Col.PANEL) {
                    row.setPanel(panelFromDisplayName((String) value));
                }
            }
        });
    }

    /**
     * Get display name for a panel (or "Hidden" for STAGING).
     */
    private String getPanelDisplayName(PanelName panel) {
        if (panel == null || panel == PanelName.STAGING) {
            return "Hidden";
        }
        return panel.name();
    }

    /**
     * Get PanelName from display name.
     */
    private PanelName panelFromDisplayName(String displayName) {
        if ("Hidden".equals(displayName)) {
            return PanelName.STAGING;
        }
        try {
            return PanelName.valueOf(displayName);
        } catch (IllegalArgumentException e) {
            return PanelName.STAGING;
        }
    }

    /**
     * Get available panel display names for the selected layout.
     */
    private String[] getAvailablePanelDisplayNames() {
        PanelName[] panels = getAvailablePanelsForLayout(selectedLayout);
        String[] result = new String[panels.length + 1];
        for (int i = 0; i < panels.length; i++) {
            result[i] = panels[i].name();
        }
        result[panels.length] = "Hidden";
        return result;
    }

    /**
     * Get available panels for a layout.
     */
    private PanelName[] getAvailablePanelsForLayout(LayoutName layoutName) {
        return switch (layoutName) {
            case EMPTY -> new PanelName[0];
            case CENTER_LOG -> new PanelName[]{PanelName.CENTER_LEFT, PanelName.BOTTOM};
            case THREE_PANEL -> new PanelName[]{PanelName.LEFT_UPPER, PanelName.CENTER_LEFT, PanelName.RIGHT_UPPER};
            case FIVE_PANEL -> new PanelName[]{PanelName.LEFT_UPPER, PanelName.CENTER_LEFT, PanelName.CENTER_RIGHT, PanelName.RIGHT_UPPER, PanelName.BOTTOM};
            case SEVEN_PANEL -> new PanelName[]{PanelName.LEFT_UPPER, PanelName.LEFT_LOWER, PanelName.CENTER_LEFT, PanelName.CENTER_RIGHT, PanelName.RIGHT_UPPER, PanelName.RIGHT_LOWER, PanelName.BOTTOM};
        };
    }

    /**
     * Update available panels when layout changes.
     */
    private void updateAvailablePanels() {
        PanelName[] available = getAvailablePanelsForLayout(selectedLayout);
        List<PanelName> availableList = Arrays.asList(available);

        // Refit panels that are no longer available
        for (FrameMappingRow row : frameMappings) {
            PanelName current = row.getPanel();
            if (current != null && current != PanelName.STAGING && !availableList.contains(current)) {
                // Panel not available, set to Hidden
                row.setPanel(PanelName.STAGING);
            }
        }

        // Recreate table to update combo options
        if (dsTable != null && !dsTable.isDisposed()) {
            dsTable.dispose();
        }
        createDSTable();
        composite.layout(true);
    }

    /**
     * Get the selected layout.
     */
    public LayoutName getSelectedLayout() {
        return selectedLayout;
    }

    /**
     * Check if layout has changed.
     */
    public boolean hasLayoutChanged() {
        return selectedLayout != originalLayout;
    }

    /**
     * Get frame mappings for applying changes.
     */
    public List<FrameMappingRow> getFrameMappings() {
        return frameMappings;
    }

    /**
     * Apply layout and frame mapping changes.
     */
    public void apply() {
        FrameManager frameManager = app.getFrameManager();
        if (frameManager == null) return;

        // Switch layout if changed
        if (hasLayoutChanged()) {
            frameManager.switchLayout(selectedLayout);
            frameManager.saveCurrentLayout();
            originalLayout = selectedLayout;
        }

        // Apply frame mappings
        for (FrameMappingRow row : frameMappings) {
            if (row.hasChanged()) {
                PanelName panel = row.getPanel();
                if (panel == PanelName.STAGING) {
                    frameManager.hide(row.getFrameId());
                } else {
                    frameManager.route(row.getFrameId(), panel);
                }
            }
        }

        log.info("Layouts page changes applied");
    }
}
