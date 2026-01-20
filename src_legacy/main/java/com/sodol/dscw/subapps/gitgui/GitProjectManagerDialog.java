package com.sodol.dscw.subapps.gitgui;

import com.sodol.dscw.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Dialog to manage the list of git project directories.
 */
public class GitProjectManagerDialog extends Dialog {

    protected final App app;

    public App getApp() {
        return app;
    }

    private final GitGuiSubapp subapp;
    private Table projectTable;

    public GitProjectManagerDialog(Shell parent, App app, GitGuiSubapp subapp) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.app = app;
        this.subapp = subapp;
        setText("Manage Git Projects");
    }

    public void open() {
        Shell parent = getParent();
        Shell shell = new Shell(parent, getStyle());
        shell.setText(getText());
        shell.setSize(500, 300);

        // Center on parent
        int x = parent.getBounds().x + (parent.getBounds().width - shell.getSize().x) / 2;
        int y = parent.getBounds().y + (parent.getBounds().height - shell.getSize().y) / 2;
        shell.setLocation(x, y);

        createContents(shell);
        shell.open();

        Display display = parent.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
    }

    private void createContents(Shell shell) {
        shell.setLayout(new GridLayout(1, false));

        // Table of projects
        projectTable = new Table(shell, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        projectTable.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        projectTable.setHeaderVisible(true);
        projectTable.setLinesVisible(true);

        Font font = this.getApp().getAppFont();
        if (font != null) {
            projectTable.setFont(font);
        }

        TableColumn nameCol = new TableColumn(projectTable, SWT.NONE);
        nameCol.setText("Name");
        nameCol.setWidth(120);

        TableColumn pathCol = new TableColumn(projectTable, SWT.NONE);
        pathCol.setText("Path");
        pathCol.setWidth(350);

        refreshTable();

        // Button bar
        Composite buttonBar = new Composite(shell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        RowLayout rowLayout = new RowLayout(SWT.HORIZONTAL);
        rowLayout.spacing = 8;
        buttonBar.setLayout(rowLayout);

        Button addButton = new Button(buttonBar, SWT.PUSH);
        addButton.setText("Add...");
        addButton.addListener(SWT.Selection, e -> addProject(shell));

        Button removeButton = new Button(buttonBar, SWT.PUSH);
        removeButton.setText("Remove");
        removeButton.addListener(SWT.Selection, e -> removeSelected());

        // Spacer
        Label spacer = new Label(buttonBar, SWT.NONE);
        spacer.setLayoutData(new RowData(200, 1));

        Button closeButton = new Button(buttonBar, SWT.PUSH);
        closeButton.setText("Close");
        closeButton.addListener(SWT.Selection, e -> shell.close());
    }

    private void refreshTable() {
        projectTable.removeAll();
        List<Path> projects = subapp.getProjects();
        for (Path p : projects) {
            TableItem item = new TableItem(projectTable, SWT.NONE);
            item.setText(0, p.getFileName().toString());
            item.setText(1, p.toString());
            item.setData(p);
        }
    }

    private void addProject(Shell shell) {
        DirectoryDialog dialog = new DirectoryDialog(shell);
        dialog.setText("Select Git Repository");
        dialog.setMessage("Choose a directory containing a git repository");

        String selected = dialog.open();
        if (selected != null) {
            Path path = Path.of(selected);

            // Verify it's a git repository
            if (!Files.isDirectory(path.resolve(".git"))) {
                MessageBox mb = new MessageBox(shell, SWT.ICON_WARNING | SWT.OK);
                mb.setText("Not a Git Repository");
                mb.setMessage("The selected directory does not appear to be a git repository.\n\n" +
                    "No .git folder found.");
                mb.open();
                return;
            }

            subapp.addProject(path);
            refreshTable();
        }
    }

    private void removeSelected() {
        int idx = projectTable.getSelectionIndex();
        if (idx >= 0) {
            TableItem item = projectTable.getItem(idx);
            Path path = (Path) item.getData();
            subapp.removeProject(path);
            refreshTable();
        }
    }
}
