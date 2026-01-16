package com.sodol.japp.ui.options;

import com.sodol.japp.core.SubappInfoCfg;
import com.sodol.japp.core.SubappInfoRowCfg;
import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab producer for subapp configuration.
 * Shows subapp list with enabled/description/iconName fields.
 */
public class SubappsTabProducer implements OptionsDlgTabProducer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String DEFAULT_SUBAPP_CLASS = "com.sodol.japp.subapps.default_subapp.DefaultSubapp";

    private final SubappInfoCfg subappInfoCfg;

    // Pending changes (applied on OK)
    private final Map<String, SubappRowEdit> pendingChanges = new HashMap<>();

    // UI
    private DSTable<SubappRowEdit> table;

    // Column IDs
    private enum Col { CLASS_NAME, ENABLED, DESCRIPTION, ICON_NAME }

    public SubappsTabProducer(SubappInfoCfg subappInfoCfg) {
        this.subappInfoCfg = subappInfoCfg;
    }

    @Override
    public String getTabName() {
        return "Subapps";
    }

    @Override
    public DS_Cfg getCfg() {
        return null; // Custom UI
    }

    @Override
    public boolean hasCustomUI() {
        return true;
    }

    @Override
    public void createContent(Composite parent, CfgEditInfo editInfo) {
        // Reset pending changes and build edit rows
        pendingChanges.clear();
        for (SubappInfoRowCfg row : subappInfoCfg.getRows().values()) {
            SubappRowEdit edit = new SubappRowEdit(row);
            pendingChanges.put(row.getClassName(), edit);
        }

        // Single column layout
        parent.setLayout(new GridLayout(1, false));

        // Create table
        table = new DSTable<>(parent, SWT.BORDER | SWT.FULL_SELECTION);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Add columns
        table.addColumn(new DSColumn(Col.CLASS_NAME, "Subapp", DSColumnType.TEXT, 250, false, null, null));
        table.addColumn(new DSColumn(Col.ENABLED, "Enabled", DSColumnType.CHECKBOX, 70, true, null, null));
        table.addColumn(new DSColumn(Col.DESCRIPTION, "Description", DSColumnType.TEXT, 200, true, null, null));
        table.addColumn(new DSColumn(Col.ICON_NAME, "Icon", DSColumnType.TEXT, 100, true, null, null));

        table.setModel(new SubappsTableModel());
    }

    @Override
    public void onConfigUpdated() {
        // Apply pending changes to config
        for (SubappRowEdit edit : pendingChanges.values()) {
            SubappInfoRowCfg row = subappInfoCfg.getRows().get(edit.className);
            if (row != null) {
                row.setEnabled(edit.enabled);
                row.setDescription(edit.description);
                row.setIconName(edit.iconName);
            }
        }

        log.info("Subapp config updated: {} entries", pendingChanges.size());
    }

    /**
     * Get short display name from class name (last 2 segments).
     */
    private String getShortName(String className) {
        String[] parts = className.split("\\.");
        if (parts.length >= 2) {
            return parts[parts.length - 2] + "." + parts[parts.length - 1];
        }
        return className;
    }

    // =========================================================================
    // Edit row (pending changes holder)
    // =========================================================================

    static class SubappRowEdit {
        String className;
        boolean enabled;
        String description;
        String iconName;

        SubappRowEdit(SubappInfoRowCfg row) {
            this.className = row.getClassName();
            this.enabled = row.isEnabled();
            this.description = row.getDescription();
            this.iconName = row.getIconName();
        }

        boolean isDefaultSubapp() {
            return DEFAULT_SUBAPP_CLASS.equals(className);
        }
    }

    // =========================================================================
    // Table model
    // =========================================================================

    private class SubappsTableModel implements DSTableModel<SubappRowEdit> {

        @Override
        public List<SubappRowEdit> getItems() {
            List<SubappRowEdit> items = new ArrayList<>(pendingChanges.values());
            items.sort((a, b) -> a.className.compareToIgnoreCase(b.className));
            return items;
        }

        @Override
        public Object getValue(SubappRowEdit item, Enum<?> columnId) {
            if (columnId == Col.CLASS_NAME) {
                return getShortName(item.className);
            } else if (columnId == Col.ENABLED) {
                return item.enabled;
            } else if (columnId == Col.DESCRIPTION) {
                return item.description;
            } else if (columnId == Col.ICON_NAME) {
                return item.iconName;
            }
            return null;
        }

        @Override
        public void setValue(SubappRowEdit item, Enum<?> columnId, Object value) {
            if (columnId == Col.ENABLED) {
                item.enabled = Boolean.TRUE.equals(value);
            } else if (columnId == Col.DESCRIPTION) {
                item.description = value != null ? value.toString() : "";
            } else if (columnId == Col.ICON_NAME) {
                item.iconName = value != null ? value.toString() : "";
            }
        }

        @Override
        public boolean isCellEditable(SubappRowEdit item, Enum<?> columnId) {
            // DefaultSubapp's enabled checkbox is not editable
            if (columnId == Col.ENABLED && item.isDefaultSubapp()) {
                return false;
            }
            return true;
        }
    }
}
