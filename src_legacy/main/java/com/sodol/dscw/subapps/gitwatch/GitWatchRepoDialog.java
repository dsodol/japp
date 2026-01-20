package com.sodol.dscw.subapps.gitwatch;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Dialog to add or edit a watched repository.
 */
public class GitWatchRepoDialog extends Dialog {

    private final WatchedRepo existingRepo;  // null for add, non-null for edit
    private WatchedRepo result;
    private final com.sodol.dscw.App app;

    // UI controls
    private Text pathText;
    private Text nameText;
    private Spinner pollSpinner;
    private Spinner debounceSpinner;

    public GitWatchRepoDialog(Shell parent, WatchedRepo existingRepo, com.sodol.dscw.App app) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.existingRepo = existingRepo;
        this.app = app;
        setText(existingRepo == null ? "Add Repository" : "Edit Repository");
    }

    public com.sodol.dscw.App getApp() {
        return app;
    }

    /**
     * Open the dialog and return the result.
     * @return The WatchedRepo, or null if cancelled
     */
    public WatchedRepo open() {
        Shell parent = getParent();
        Shell shell = new Shell(parent, getStyle());
        shell.setText(getText());
        shell.setSize(450, 250);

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

        return result;
    }

    private void createContents(Shell shell) {
        shell.setLayout(new GridLayout(1, false));

        Font font = this.getApp().getAppFont();

        // Form area
        Composite form = new Composite(shell, SWT.NONE);
        form.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout formLayout = new GridLayout(3, false);
        formLayout.marginWidth = 10;
        formLayout.marginHeight = 10;
        form.setLayout(formLayout);

        // Path row
        Label pathLabel = new Label(form, SWT.NONE);
        pathLabel.setText("Path:");

        pathText = new Text(form, SWT.BORDER);
        pathText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        if (font != null) pathText.setFont(font);

        Button browseButton = new Button(form, SWT.PUSH);
        browseButton.setText("Browse...");
        browseButton.addListener(SWT.Selection, e -> browsePath(shell));

        // Name row
        Label nameLabel = new Label(form, SWT.NONE);
        nameLabel.setText("Name:");

        nameText = new Text(form, SWT.BORDER);
        nameText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        if (font != null) nameText.setFont(font);

        // Poll interval row
        Label pollLabel = new Label(form, SWT.NONE);
        pollLabel.setText("Poll interval:");

        Composite pollComposite = new Composite(form, SWT.NONE);
        pollComposite.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));
        pollComposite.setLayout(new RowLayout(SWT.HORIZONTAL));

        pollSpinner = new Spinner(pollComposite, SWT.BORDER);
        pollSpinner.setMinimum(1);
        pollSpinner.setMaximum(300);
        pollSpinner.setSelection(WatchedRepo.DEFAULT_POLL_INTERVAL_MS / 1000);

        Label pollUnitLabel = new Label(pollComposite, SWT.NONE);
        pollUnitLabel.setText("seconds");

        // Debounce row
        Label debounceLabel = new Label(form, SWT.NONE);
        debounceLabel.setText("Debounce:");

        Composite debounceComposite = new Composite(form, SWT.NONE);
        debounceComposite.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));
        debounceComposite.setLayout(new RowLayout(SWT.HORIZONTAL));

        debounceSpinner = new Spinner(debounceComposite, SWT.BORDER);
        debounceSpinner.setMinimum(1);
        debounceSpinner.setMaximum(60);
        debounceSpinner.setSelection(WatchedRepo.DEFAULT_DEBOUNCE_MS / 1000);

        Label debounceUnitLabel = new Label(debounceComposite, SWT.NONE);
        debounceUnitLabel.setText("seconds");

        // Populate if editing
        if (existingRepo != null) {
            pathText.setText(existingRepo.path().toString());
            pathText.setEnabled(false);  // Can't change path
            browseButton.setEnabled(false);
            nameText.setText(existingRepo.name());
            pollSpinner.setSelection(existingRepo.pollIntervalMs() / 1000);
            debounceSpinner.setSelection(existingRepo.debounceMs() / 1000);
        }

        // Auto-fill name when path changes
        pathText.addListener(SWT.Modify, e -> {
            if (nameText.getText().isBlank()) {
                String pathStr = pathText.getText();
                if (!pathStr.isBlank()) {
                    Path p = Path.of(pathStr);
                    nameText.setText(p.getFileName().toString());
                }
            }
        });

        // Button bar
        Composite buttonBar = new Composite(shell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        RowLayout rowLayout = new RowLayout(SWT.HORIZONTAL);
        rowLayout.spacing = 8;
        buttonBar.setLayout(rowLayout);

        Button okButton = new Button(buttonBar, SWT.PUSH);
        okButton.setText(existingRepo == null ? "Add" : "Save");
        okButton.setLayoutData(new RowData(80, SWT.DEFAULT));
        okButton.addListener(SWT.Selection, e -> {
            if (validate(shell)) {
                buildResult();
                shell.close();
            }
        });

        Button cancelButton = new Button(buttonBar, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new RowData(80, SWT.DEFAULT));
        cancelButton.addListener(SWT.Selection, e -> {
            result = null;
            shell.close();
        });

        shell.setDefaultButton(okButton);

        // Focus
        if (existingRepo == null) {
            pathText.setFocus();
        } else {
            nameText.setFocus();
        }
    }

    private void browsePath(Shell shell) {
        DirectoryDialog dialog = new DirectoryDialog(shell);
        dialog.setText("Select Git Repository");
        dialog.setMessage("Choose a directory containing a git repository");

        String selected = dialog.open();
        if (selected != null) {
            pathText.setText(selected);

            // Auto-fill name
            if (nameText.getText().isBlank()) {
                Path p = Path.of(selected);
                nameText.setText(p.getFileName().toString());
            }
        }
    }

    private boolean validate(Shell shell) {
        String pathStr = pathText.getText().trim();

        if (pathStr.isBlank()) {
            showError(shell, "Path is required.");
            pathText.setFocus();
            return false;
        }

        Path path = Path.of(pathStr);

        if (!Files.isDirectory(path)) {
            showError(shell, "Path does not exist or is not a directory.");
            pathText.setFocus();
            return false;
        }

        if (!Files.isDirectory(path.resolve(".git"))) {
            showError(shell, "Not a git repository. No .git folder found.");
            pathText.setFocus();
            return false;
        }

        String name = nameText.getText().trim();
        if (name.isBlank()) {
            showError(shell, "Name is required.");
            nameText.setFocus();
            return false;
        }

        return true;
    }

    private void showError(Shell shell, String message) {
        MessageBox mb = new MessageBox(shell, SWT.ICON_ERROR | SWT.OK);
        mb.setText("Validation Error");
        mb.setMessage(message);
        mb.open();
    }

    private void buildResult() {
        Path path = existingRepo != null ? existingRepo.path() : Path.of(pathText.getText().trim());
        String name = nameText.getText().trim();
        int pollMs = pollSpinner.getSelection() * 1000;
        int debounceMs = debounceSpinner.getSelection() * 1000;
        boolean paused = existingRepo != null ? existingRepo.paused() : false;

        result = new WatchedRepo(path, name, pollMs, debounceMs, paused);
    }
}
