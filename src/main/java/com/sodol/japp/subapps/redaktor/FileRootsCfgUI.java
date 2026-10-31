package com.sodol.japp.subapps.redaktor;

import com.sodol.japp.ui.dstable.DSColumn;
import com.sodol.japp.ui.dstable.DSColumnType;
import com.sodol.japp.ui.dstable.DSTable;
import com.sodol.japp.ui.dstable.DSTableModel;
import com.sodol.japp.ui.options.CfgUI;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;

/**
 * Configuration UI for Redaktor file roots.
 * Shows a table of alias → path mappings with Add, Edit, Delete buttons.
 */
public class FileRootsCfgUI extends CfgUI {

    private enum Column { ALIAS, PATH }

    private final Map<String, RedaktorFileRootRowCfg> sourceMap;
    private final List<RedaktorFileRootRowCfg> workingList;
    private final DSTable<RedaktorFileRootRowCfg> table;

    /** Called after the table changes: (oldAlias, newAlias) for a rename, (null, null) otherwise. */
    private BiConsumer<String, String> onRootsChanged;

    public void setOnRootsChanged(BiConsumer<String, String> onRootsChanged) {
        this.onRootsChanged = onRootsChanged;
    }

    /** Aliases currently in the table, including unapplied edits, sorted. */
    public List<String> getAliases() {
        TreeSet<String> aliases = new TreeSet<>();
        for (RedaktorFileRootRowCfg row : workingList) {
            aliases.add(row.getAlias());
        }
        return new ArrayList<>(aliases);
    }

    private void fireRootsChanged(String oldAlias, String newAlias) {
        if (onRootsChanged != null) {
            onRootsChanged.accept(oldAlias, newAlias);
        }
    }

    public FileRootsCfgUI(Composite parent, Map<String, RedaktorFileRootRowCfg> fileRoots) {
        super(createPanel(parent));
        this.sourceMap = fileRoots;
        this.workingList = new ArrayList<>();

        // Copy source data to working list
        for (RedaktorFileRootRowCfg row : fileRoots.values()) {
            workingList.add(new RedaktorFileRootRowCfg(row.getAlias(), row.getPath()));
        }

        Composite panel = getPanel();

        // Group with title
        Group group = new Group(panel, SWT.NONE);
        group.setText("File Roots");
        group.setLayout(new GridLayout(2, false));
        group.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // Table
        table = new DSTable<>(group, SWT.BORDER | SWT.SINGLE);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        table.addColumn(new DSColumn(Column.ALIAS, "Alias", DSColumnType.TEXT, 150, false, null, null));
        table.addColumn(new DSColumn(Column.PATH, "Path", DSColumnType.TEXT, 350, false, null, null));

        table.setModel(new DSTableModel<>() {
            @Override
            public List<RedaktorFileRootRowCfg> getItems() {
                return workingList;
            }

            @Override
            public Object getValue(RedaktorFileRootRowCfg item, Enum<?> columnId) {
                return switch ((Column) columnId) {
                    case ALIAS -> item.getAlias();
                    case PATH -> item.getPath();
                };
            }

            @Override
            public void setValue(RedaktorFileRootRowCfg item, Enum<?> columnId, Object value) {
                // Read-only table, editing via dialog
            }
        });

        // Button bar
        Composite buttonBar = new Composite(group, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));
        RowLayout buttonLayout = new RowLayout(SWT.VERTICAL);
        buttonLayout.spacing = 4;
        buttonLayout.fill = true;
        buttonBar.setLayout(buttonLayout);

        Button addBtn = new Button(buttonBar, SWT.PUSH);
        addBtn.setText("Add...");
        addBtn.addListener(SWT.Selection, e -> onAdd());

        Button editBtn = new Button(buttonBar, SWT.PUSH);
        editBtn.setText("Edit...");
        editBtn.addListener(SWT.Selection, e -> onEdit());

        Button deleteBtn = new Button(buttonBar, SWT.PUSH);
        deleteBtn.setText("Delete");
        deleteBtn.addListener(SWT.Selection, e -> onDelete());

        // Enable/disable edit and delete based on selection
        table.getTable().addListener(SWT.Selection, e -> {
            boolean hasSelection = table.getSelection() != null;
            editBtn.setEnabled(hasSelection);
            deleteBtn.setEnabled(hasSelection);
        });

        editBtn.setEnabled(false);
        deleteBtn.setEnabled(false);
    }

    private static Composite createPanel(Composite parent) {
        Composite panel = new Composite(parent, SWT.NONE);
        panel.setLayout(new GridLayout(1, false));
        panel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
        return panel;
    }

    private void onAdd() {
        EditDialog dlg = new EditDialog(getPanel().getShell(), null);
        RedaktorFileRootRowCfg result = dlg.open();
        if (result != null) {
            // Check for duplicate alias
            for (RedaktorFileRootRowCfg row : workingList) {
                if (row.getAlias().equals(result.getAlias())) {
                    MessageBox mb = new MessageBox(getPanel().getShell(), SWT.ICON_WARNING | SWT.OK);
                    mb.setText("Duplicate Alias");
                    mb.setMessage("An entry with alias '" + result.getAlias() + "' already exists.");
                    mb.open();
                    return;
                }
            }
            workingList.add(result);
            table.refresh();
            fireRootsChanged(null, null);
        }
    }

    private void onEdit() {
        RedaktorFileRootRowCfg selected = table.getSelection();
        if (selected == null) return;

        String originalAlias = selected.getAlias();
        EditDialog dlg = new EditDialog(getPanel().getShell(), selected);
        RedaktorFileRootRowCfg result = dlg.open();
        if (result != null) {
            // Check for duplicate alias (if alias changed)
            if (!result.getAlias().equals(originalAlias)) {
                for (RedaktorFileRootRowCfg row : workingList) {
                    if (row.getAlias().equals(result.getAlias())) {
                        MessageBox mb = new MessageBox(getPanel().getShell(), SWT.ICON_WARNING | SWT.OK);
                        mb.setText("Duplicate Alias");
                        mb.setMessage("An entry with alias '" + result.getAlias() + "' already exists.");
                        mb.open();
                        return;
                    }
                }
            }
            selected.setAlias(result.getAlias());
            selected.setPath(result.getPath());
            table.refresh();
            fireRootsChanged(originalAlias, result.getAlias());
        }
    }

    private void onDelete() {
        RedaktorFileRootRowCfg selected = table.getSelection();
        if (selected == null) return;

        workingList.remove(selected);
        table.refresh();
        fireRootsChanged(null, null);
    }

    @Override
    public void apply() {
        sourceMap.clear();
        for (RedaktorFileRootRowCfg row : workingList) {
            sourceMap.put(row.getAlias(), row);
        }
    }

    // =========================================================================
    // Inner Edit Dialog
    // =========================================================================

    private static class EditDialog extends Dialog {
        private RedaktorFileRootRowCfg result;
        private final RedaktorFileRootRowCfg initial;

        private Text aliasText;
        private Text pathText;

        public EditDialog(Shell parent, RedaktorFileRootRowCfg initial) {
            super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
            this.initial = initial;
        }

        public RedaktorFileRootRowCfg open() {
            Shell parent = getParent();
            Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
            shell.setText(initial == null ? "Add File Root" : "Edit File Root");
            shell.setLayout(new GridLayout(3, false));

            // Alias row
            Label aliasLabel = new Label(shell, SWT.NONE);
            aliasLabel.setText("Alias:");

            aliasText = new Text(shell, SWT.BORDER);
            aliasText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
            if (initial != null) {
                aliasText.setText(initial.getAlias());
            }

            // Path row
            Label pathLabel = new Label(shell, SWT.NONE);
            pathLabel.setText("Path:");

            pathText = new Text(shell, SWT.BORDER);
            pathText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
            if (initial != null) {
                pathText.setText(initial.getPath());
            }

            Button browseBtn = new Button(shell, SWT.PUSH);
            browseBtn.setText("...");
            browseBtn.addListener(SWT.Selection, e -> {
                DirectoryDialog dirDlg = new DirectoryDialog(shell);
                dirDlg.setText("Select Directory");
                if (!pathText.getText().isEmpty()) {
                    dirDlg.setFilterPath(pathText.getText());
                }
                String selected = dirDlg.open();
                if (selected != null) {
                    pathText.setText(selected);
                }
            });

            // Button row
            Composite buttonBar = new Composite(shell, SWT.NONE);
            buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false, 3, 1));
            buttonBar.setLayout(new RowLayout(SWT.HORIZONTAL));

            Button okBtn = new Button(buttonBar, SWT.PUSH);
            okBtn.setText("OK");
            okBtn.addListener(SWT.Selection, e -> {
                String alias = aliasText.getText().trim();
                String path = pathText.getText().trim();

                if (alias.isEmpty()) {
                    MessageBox mb = new MessageBox(shell, SWT.ICON_WARNING | SWT.OK);
                    mb.setText("Validation Error");
                    mb.setMessage("Alias cannot be empty.");
                    mb.open();
                    return;
                }

                if (path.isEmpty()) {
                    MessageBox mb = new MessageBox(shell, SWT.ICON_WARNING | SWT.OK);
                    mb.setText("Validation Error");
                    mb.setMessage("Path cannot be empty.");
                    mb.open();
                    return;
                }

                result = new RedaktorFileRootRowCfg(alias, path);
                shell.close();
            });

            Button cancelBtn = new Button(buttonBar, SWT.PUSH);
            cancelBtn.setText("Cancel");
            cancelBtn.addListener(SWT.Selection, e -> shell.close());

            shell.setDefaultButton(okBtn);
            shell.pack();
            shell.setMinimumSize(400, shell.getSize().y);

            // Center on parent
            shell.setLocation(
                parent.getLocation().x + (parent.getSize().x - shell.getSize().x) / 2,
                parent.getLocation().y + (parent.getSize().y - shell.getSize().y) / 2
            );

            shell.open();

            Display display = parent.getDisplay();
            while (!shell.isDisposed()) {
                if (!display.readAndDispatch()) {
                    display.sleep();
                }
            }

            return result;
        }
    }
}
