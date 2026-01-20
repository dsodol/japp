package com.sodol.dscw.subapps.headlessrider;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import java.util.List;

/**
 * Dialog for managing HeadlessRider project configurations.
 * Shows list of projects with Add/Edit/Remove/Up/Down buttons.
 */
public class ProjectManagerDialog {

    private final Shell parent;
    private final ProjectConfigStore store;

    private Shell shell;
    private Table projectTable;
    private Button editButton;
    private Button removeButton;
    private Button upButton;
    private Button downButton;

    public ProjectManagerDialog(Shell parent, ProjectConfigStore store) {
        this.parent = parent;
        this.store = store;
    }

    /**
     * Open the dialog.
     */
    public void open() {
        createContents();
        refreshTable();

        shell.pack();
        shell.setMinimumSize(500, 350);
        shell.setSize(600, 400);

        // Center on parent
        if (parent != null) {
            var parentBounds = parent.getBounds();
            var shellSize = shell.getSize();
            shell.setLocation(
                parentBounds.x + (parentBounds.width - shellSize.x) / 2,
                parentBounds.y + (parentBounds.height - shellSize.y) / 2
            );
        }

        shell.open();

        Display display = shell.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
    }

    private void createContents() {
        shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("Manage Projects");
        shell.setLayout(new GridLayout(1, false));

        // Main content area
        Composite content = new Composite(shell, SWT.NONE);
        content.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        content.setLayout(new GridLayout(2, false));

        // Project table
        projectTable = new Table(content, SWT.BORDER | SWT.SINGLE | SWT.FULL_SELECTION);
        projectTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        projectTable.setHeaderVisible(true);
        projectTable.setLinesVisible(true);

        TableColumn nameCol = new TableColumn(projectTable, SWT.NONE);
        nameCol.setText("Name");
        nameCol.setWidth(150);

        TableColumn pathCol = new TableColumn(projectTable, SWT.NONE);
        pathCol.setText("Path");
        pathCol.setWidth(350);

        projectTable.addListener(SWT.Selection, e -> updateButtonStates());
        projectTable.addListener(SWT.DefaultSelection, e -> handleEdit());  // Double-click

        // Button panel
        Composite buttonPanel = new Composite(content, SWT.NONE);
        buttonPanel.setLayoutData(new GridData(SWT.CENTER, SWT.TOP, false, false));
        buttonPanel.setLayout(new GridLayout(1, true));

        Button addButton = new Button(buttonPanel, SWT.PUSH);
        addButton.setText("Add...");
        addButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        addButton.addListener(SWT.Selection, e -> handleAdd());

        editButton = new Button(buttonPanel, SWT.PUSH);
        editButton.setText("Edit...");
        editButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        editButton.addListener(SWT.Selection, e -> handleEdit());

        removeButton = new Button(buttonPanel, SWT.PUSH);
        removeButton.setText("Remove");
        removeButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        removeButton.addListener(SWT.Selection, e -> handleRemove());

        // Separator
        Label sep = new Label(buttonPanel, SWT.SEPARATOR | SWT.HORIZONTAL);
        sep.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        upButton = new Button(buttonPanel, SWT.PUSH);
        upButton.setText("Move Up");
        upButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        upButton.addListener(SWT.Selection, e -> handleMoveUp());

        downButton = new Button(buttonPanel, SWT.PUSH);
        downButton.setText("Move Down");
        downButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        downButton.addListener(SWT.Selection, e -> handleMoveDown());

        // Bottom button bar
        Composite bottomBar = new Composite(shell, SWT.NONE);
        bottomBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        bottomBar.setLayout(new GridLayout(1, false));

        Button closeButton = new Button(bottomBar, SWT.PUSH);
        closeButton.setText("Close");
        closeButton.setLayoutData(new GridData(100, SWT.DEFAULT));
        closeButton.addListener(SWT.Selection, e -> shell.close());
        shell.setDefaultButton(closeButton);

        updateButtonStates();
    }

    private void refreshTable() {
        projectTable.removeAll();

        List<ProjectConfig> projects = store.getAll();
        for (ProjectConfig project : projects) {
            TableItem item = new TableItem(projectTable, SWT.NONE);
            item.setText(0, project.getDisplayName());
            item.setText(1, project.path().toString());
            item.setData(project);
        }

        updateButtonStates();
    }

    private void updateButtonStates() {
        int selectionIndex = projectTable.getSelectionIndex();
        boolean hasSelection = selectionIndex >= 0;
        int itemCount = projectTable.getItemCount();

        editButton.setEnabled(hasSelection);
        removeButton.setEnabled(hasSelection);
        upButton.setEnabled(hasSelection && selectionIndex > 0);
        downButton.setEnabled(hasSelection && selectionIndex < itemCount - 1);
    }

    private void handleAdd() {
        ProjectEditDialog dialog = new ProjectEditDialog(shell);
        ProjectConfig result = dialog.open();
        if (result != null) {
            store.add(result);
            refreshTable();

            // Select the new item
            int lastIndex = projectTable.getItemCount() - 1;
            if (lastIndex >= 0) {
                projectTable.select(lastIndex);
                updateButtonStates();
            }
        }
    }

    private void handleEdit() {
        int index = projectTable.getSelectionIndex();
        if (index < 0) return;

        TableItem item = projectTable.getItem(index);
        ProjectConfig project = (ProjectConfig) item.getData();

        ProjectEditDialog dialog = new ProjectEditDialog(shell, project);
        ProjectConfig result = dialog.open();
        if (result != null) {
            store.update(result);
            refreshTable();
            projectTable.select(index);
            updateButtonStates();
        }
    }

    private void handleRemove() {
        int index = projectTable.getSelectionIndex();
        if (index < 0) return;

        TableItem item = projectTable.getItem(index);
        ProjectConfig project = (ProjectConfig) item.getData();

        MessageBox mb = new MessageBox(shell, SWT.ICON_QUESTION | SWT.YES | SWT.NO);
        mb.setText("Remove Project");
        mb.setMessage("Remove \"" + project.getDisplayName() + "\" from the list?\n\n" +
                      "This does not delete any files.");
        if (mb.open() == SWT.YES) {
            store.remove(project.id());
            refreshTable();

            // Select nearby item
            if (index >= projectTable.getItemCount()) {
                index = projectTable.getItemCount() - 1;
            }
            if (index >= 0) {
                projectTable.select(index);
            }
            updateButtonStates();
        }
    }

    private void handleMoveUp() {
        int index = projectTable.getSelectionIndex();
        if (index <= 0) return;

        TableItem item = projectTable.getItem(index);
        ProjectConfig project = (ProjectConfig) item.getData();

        store.moveUp(project.id());
        refreshTable();
        projectTable.select(index - 1);
        updateButtonStates();
    }

    private void handleMoveDown() {
        int index = projectTable.getSelectionIndex();
        if (index < 0 || index >= projectTable.getItemCount() - 1) return;

        TableItem item = projectTable.getItem(index);
        ProjectConfig project = (ProjectConfig) item.getData();

        store.moveDown(project.id());
        refreshTable();
        projectTable.select(index + 1);
        updateButtonStates();
    }
}
