package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.Subapp;
import com.sodol.dscw.settings2.DS_ORM;
import com.sodol.dscw.settings2.DS_SettingsCollectionRow;

/**
 * Row class for enabled subapps — defines the table structure.
 *
 * This is the row class for {@link EnabledSubappsSettings} (the collection class).
 * Protected fields become table columns.
 *
 * Table: com_sodol_dscw_subapps_defaultsubapp_EnabledSubappRow
 * Columns:
 * - subappClass TEXT (primary key, stored as FQCN)
 * - enabled INTEGER (boolean)
 *
 * @see EnabledSubappsSettings Collection class that holds rows
 */
public class EnabledSubappRow implements DS_SettingsCollectionRow {

    @DS_ORM protected Class<? extends Subapp> subappClass;
    @DS_ORM protected boolean enabled = true;

    public EnabledSubappRow() {
    }

    public EnabledSubappRow(Class<? extends Subapp> subappClass, boolean enabled) {
        this.subappClass = subappClass;
        this.enabled = enabled;
    }

    public Class<? extends Subapp> getSubappClass() { return subappClass; }
    public void setSubappClass(Class<? extends Subapp> subappClass) { this.subappClass = subappClass; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
}
