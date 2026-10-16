package com.sodol.japp.ui.options;

import com.sodol.japp.core.ModuleRegistry;
import com.sodol.japp.core.ModuleRowCfg;
import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tab producer for external modules. Add picks a module directory and reads its manifest; both
 * directories stay editable, because a module need not keep its classes under {@code out}.
 */
public class ModulesTabProducer implements OptionsDlgTabProducer {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private final Map<String, ModuleRowCfg> modules;

    /** Pending edits, applied on OK. */
    private final List<ModuleRowEdit> edits = new ArrayList<>();

    private DSTable<ModuleRowEdit> table;

    private enum Col { ID, ENABLED, MODULE_DIR, CLASSES_DIR, DESCRIPTION }

    public ModulesTabProducer(Map<String, ModuleRowCfg> modules) {
        this.modules = modules;
    }

    @Override
    public String getOptionsDlgTabName() {
        return "Modules";
    }

    @Override
    public CfgUI createOptionsDlgCfgUI(Composite parent) {
        edits.clear();
        for (ModuleRowCfg row : modules.values()) {
            edits.add(new ModuleRowEdit(row));
        }

        parent.setLayout(new GridLayout(1, false));

        table = new DSTable<>(parent, SWT.BORDER | SWT.FULL_SELECTION);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table.addColumn(new DSColumn(Col.ID, "Id", DSColumnType.TEXT, 120, true, null, null));
        table.addColumn(new DSColumn(Col.ENABLED, "Enabled", DSColumnType.CHECKBOX, 70, true, null, null));
        table.addColumn(new DSColumn(Col.MODULE_DIR, "Module directory", DSColumnType.TEXT, 260, true, null, null));
        table.addColumn(new DSColumn(Col.CLASSES_DIR, "Classes directory", DSColumnType.TEXT, 220, true, null, null));
        table.addColumn(new DSColumn(Col.DESCRIPTION, "Description", DSColumnType.TEXT, 200, true, null, null, true));
        table.setModel(new ModulesTableModel());

        Composite buttons = new Composite(parent, SWT.NONE);
        buttons.setLayout(new RowLayout(SWT.HORIZONTAL));
        buttons.setLayoutData(new GridData(SWT.LEFT, SWT.BOTTOM, true, false));

        Button addButton = new Button(buttons, SWT.PUSH);
        addButton.setText("Add...");
        addButton.addListener(SWT.Selection, e -> addModule(parent.getShell()));

        Button removeButton = new Button(buttons, SWT.PUSH);
        removeButton.setText("Remove");
        removeButton.addListener(SWT.Selection, e -> removeSelected());

        Label note = new Label(parent, SWT.WRAP);
        note.setText("A module is loaded when the application starts. Changes here take effect after a restart.");
        note.setLayoutData(new GridData(SWT.FILL, SWT.BOTTOM, true, false));

        return new CfgUI(parent) {
            @Override
            public void apply() {
                applyEdits();
            }
        };
    }

    private void addModule(Shell shell) {
        DirectoryDialog dialog = new DirectoryDialog(shell);
        dialog.setText("Module directory");
        dialog.setMessage("Pick the directory holding the module's module.json");
        String chosen = dialog.open();
        if (chosen == null) return;

        ModuleRowCfg row = ModuleRegistry.describe(Path.of(chosen));
        edits.add(new ModuleRowEdit(row));
        table.refresh();
        log.info("Module added to pending edits: {}", row);
    }

    private void removeSelected() {
        ModuleRowEdit selected = table.getSelection();
        if (selected == null) return;
        edits.remove(selected);
        table.refresh();
        log.info("Module removed from pending edits: {}", selected.id);
    }

    /** Rebuilds the map: rows can be added and removed here, not only edited. */
    private void applyEdits() {
        Map<String, ModuleRowCfg> rebuilt = new LinkedHashMap<>();
        for (ModuleRowEdit edit : edits) {
            if (edit.id.isBlank()) {
                log.warn("Module with no id dropped: {}", edit.moduleDir);
                continue;
            }
            ModuleRowCfg row = modules.get(edit.id);
            if (row == null) row = new ModuleRowCfg(edit.id);
            row.setId(edit.id);
            row.setEnabled(edit.enabled);
            row.setModuleDir(edit.moduleDir.isBlank() ? null : Path.of(edit.moduleDir));
            row.setClassesDir(edit.classesDir.isBlank() ? null : Path.of(edit.classesDir));
            row.setDescription(edit.description);
            rebuilt.put(row.getId(), row);
        }
        modules.clear();
        modules.putAll(rebuilt);
        log.info("Module config updated: {} entries", modules.size());
    }

    // =========================================================================
    // Edit row (pending changes holder)
    // =========================================================================

    static class ModuleRowEdit {
        String id;
        boolean enabled;
        String moduleDir;
        String classesDir;
        String description;

        ModuleRowEdit(ModuleRowCfg row) {
            this.id = row.getId();
            this.enabled = row.isEnabled();
            this.moduleDir = row.getModuleDir() == null ? "" : row.getModuleDir().toString();
            this.classesDir = row.getClassesDir() == null ? "" : row.getClassesDir().toString();
            this.description = row.getDescription();
        }
    }

    // =========================================================================
    // Table model
    // =========================================================================

    private class ModulesTableModel implements DSTableModel<ModuleRowEdit> {

        @Override
        public List<ModuleRowEdit> getItems() {
            return new ArrayList<>(edits);
        }

        @Override
        public Object getValue(ModuleRowEdit item, Enum<?> columnId) {
            if (columnId == Col.ID) return item.id;
            if (columnId == Col.ENABLED) return item.enabled;
            if (columnId == Col.MODULE_DIR) return item.moduleDir;
            if (columnId == Col.CLASSES_DIR) return item.classesDir;
            if (columnId == Col.DESCRIPTION) return item.description;
            return null;
        }

        @Override
        public void setValue(ModuleRowEdit item, Enum<?> columnId, Object value) {
            String text = value != null ? value.toString() : "";
            if (columnId == Col.ID) item.id = text;
            else if (columnId == Col.ENABLED) item.enabled = Boolean.TRUE.equals(value);
            else if (columnId == Col.MODULE_DIR) item.moduleDir = text;
            else if (columnId == Col.CLASSES_DIR) item.classesDir = text;
            else if (columnId == Col.DESCRIPTION) item.description = text;
        }

        @Override
        public boolean isCellEditable(ModuleRowEdit item, Enum<?> columnId) {
            return true;
        }
    }
}
