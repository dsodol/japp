package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.App;
import com.sodol.dscw.KnownSubapps;
import com.sodol.dscw.Subapp;
import com.sodol.dscw.SubappInfo;
import com.sodol.dscw.settings2.DS_MultiRowCollection;

import java.util.ArrayList;
import java.util.List;

/**
 * Collection class for subapp enabled/disabled states.
 *
 * <p>This is the collection class; {@link EnabledSubappRow} is the row class that defines
 * the table structure.
 *
 * @see EnabledSubappRow Row class that defines table columns
 */
public class EnabledSubappsSettings implements DS_MultiRowCollection {

    // Collection holder (private — not persisted)
    private List<EnabledSubappRow> rows = new ArrayList<>();

    private final App app;

    public EnabledSubappsSettings(App app) {
        this.app = app;
        for (SubappInfo subappInfo : KnownSubapps.knownSubApps) {
            boolean defaultEnabled = app.isSubAppEnabledByDefault(subappInfo.clazz);
            rows.add(new EnabledSubappRow(subappInfo.clazz, defaultEnabled));
        }
    }

    @Override
    public Class<?> getRowClass() {
        return EnabledSubappRow.class;
    }

    @Override
    public String[] getKeyFields() {
        return new String[] {"subappClass"};
    }

    @Override
    public String getCollectionField() {
        return "rows";
    }

    // Collection accessors (for ORM)
    public List<EnabledSubappRow> getRows() { return rows; }
    public void setRows(List<EnabledSubappRow> rows) {
        this.rows = rows;
        ensureDefaultSubapp();
    }

    /**
     * Ensure the default subapp row exists in the collection.
     * Adds it (enabled) if not present.
     */
    private void ensureDefaultSubapp() {
        Class<? extends Subapp> defaultClass = app.getDefaultSubappClasss();
        for (EnabledSubappRow row : rows) {
            if (defaultClass.equals(row.getSubappClass())) {
                row.setEnabled(true);
                return;
            }
        }
        // Not found - add it
        rows.add(new EnabledSubappRow(defaultClass, true));
    }

    // =========================================================================
    // Business methods
    // =========================================================================

    /**
     * Check if a subapp class is enabled.
     * Returns false if not in the collection.
     */
    public boolean isEnabled(Class<? extends Subapp> clazz) {
        for (EnabledSubappRow row : rows) {
            if (clazz.equals(row.getSubappClass())) {
                return row.isEnabled();
            }
        }
        // Not in collection - use default
        return false;
    }

    /**
     * Set enabled state for a subapp class.
     * Adds to collection if not present.
     */
    public void setEnabled(Class<? extends Subapp> clazz, boolean enabled) {
        for (EnabledSubappRow row : rows) {
            if (clazz.equals(row.getSubappClass())) {
                row.setEnabled(enabled);
                return;
            }
        }
        // Not found - add new entry
        rows.add(new EnabledSubappRow(clazz, enabled));
        ensureDefaultSubapp();
    }
}
