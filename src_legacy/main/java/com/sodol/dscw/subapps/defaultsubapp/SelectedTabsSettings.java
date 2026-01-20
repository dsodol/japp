package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.DS_MultiRowCollection;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection class for selected tab per panel.
 *
 * @see SelectedTabRow Row class that defines table columns
 */
public class SelectedTabsSettings implements DS_MultiRowCollection {

    private List<SelectedTabRow> rows = new ArrayList<>();

    @Override
    public Class<?> getRowClass() {
        return SelectedTabRow.class;
    }

    @Override
    public String[] getKeyFields() {
        return new String[] {"panelName"};
    }

    @Override
    public String getCollectionField() {
        return "rows";
    }

    // ORM accessors
    public List<SelectedTabRow> getRows() { return rows; }
    public void setRows(List<SelectedTabRow> rows) { this.rows = rows; }

    // Business methods
    public void set(PanelName panelName, String selectedFrameId) {
        // Find existing or create new
        for (SelectedTabRow row : rows) {
            if (row.getPanelName() == panelName) {
                row.setSelectedFrameId(selectedFrameId);
                return;
            }
        }
        // Not found - add new
        SelectedTabRow row = new SelectedTabRow();
        row.setPanelName(panelName);
        row.setSelectedFrameId(selectedFrameId);
        rows.add(row);
    }

    public String get(PanelName panelName) {
        for (SelectedTabRow row : rows) {
            if (row.getPanelName() == panelName) {
                return row.getSelectedFrameId();
            }
        }
        return null;
    }

    public void clear() {
        rows.clear();
    }
}
