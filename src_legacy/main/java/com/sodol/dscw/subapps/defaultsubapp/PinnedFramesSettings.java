package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.App;
import com.sodol.dscw.FrameId;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.settings2.DS_MultiRowCollection;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection class for pinned frames — holds the list of pinned frames.
 *
 * <p>This is the collection class; {@link PinnedFrameRow} is the row class that defines
 * the table structure. The FrameId composite key is automatically constructed by the
 * ORM because it extends {@link com.sodol.dscw.settings2.DS_SettingsCompositeKey}.
 *
 * @see PinnedFrameRow Row class that defines table columns
 */
public class PinnedFramesSettings implements DS_MultiRowCollection {

    // Collection holder (private — not persisted)
    private List<PinnedFrameRow> rows = new ArrayList<>();

    public PinnedFramesSettings(App app) {
        rows.add(new PinnedFrameRow(FrameId.of(app.getDefaultSubappClasss(), LogFrame.class, "singleton"), PanelName.BOTTOM, 0));
    }

    @Override
    public Class<?> getRowClass() {
        return PinnedFrameRow.class;
    }

    @Override
    public String[] getKeyFields() {
        return new String[] {"frameId"};  // ORM expands to flattened columns
    }

    @Override
    public String getCollectionField() {
        return "rows";
    }

    // No constructKeyFromColumns() needed — FrameId extends DS_SettingsCompositeKey,
    // so the ORM handles construction automatically.

    // Collection accessors (for ORM)
    public List<PinnedFrameRow> getRows() { return rows; }
    public void setRows(List<PinnedFrameRow> rows) { this.rows = rows; }

    // Business methods
    public void add(PinnedFrameRow row) {
        rows.add(row);
    }

    public void remove(FrameId frameId) {
        rows.removeIf(row -> row.getFrameId().equals(frameId));
    }

    public PinnedFrameRow find(FrameId frameId) {
        return rows.stream()
            .filter(row -> row.getFrameId().equals(frameId))
            .findFirst()
            .orElse(null);
    }
}
