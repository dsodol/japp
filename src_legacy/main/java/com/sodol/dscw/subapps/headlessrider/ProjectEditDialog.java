package com.sodol.dscw.subapps.headlessrider;

import com.sodol.dscw.Globals;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Dialog for editing a single project configuration.
 * Shows path, name, system prompt, and initial prompt.
 */
public class ProjectEditDialog {

    private final Shell parent;
    private final ProjectConfig existingConfig;  // null for new project

    private Shell shell;
    private Text pathText;
    private Text nameText;
    private Text systemPromptText;
    private Text initialPromptText;

    private ProjectConfig result;

    /**
     * Create dialog for new project.
     */
    public ProjectEditDialog(Shell parent) {
        this(parent, null);
    }

    /**
     * Create dialog for editing existing project.
     */
    public ProjectEditDialog(Shell parent, ProjectConfig existingConfig) {
        this.parent = parent;
        this.existingConfig = existingConfig;
    }

    /**
     * Open the dialog and return the result.
     * @return ProjectConfig if OK pressed, null if cancelled
     */
    public ProjectConfig open() {
        createContents();

        shell.pack();
        shell.setMinimumSize(500, 400);
        shell.setSize(600, 500);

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

        return result;
    }

    private void createContents() {
        shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText(existingConfig == null ? "Add Project" : "Edit Project");
        shell.setLayout(new GridLayout(1, false));

        // Main content area
        Composite content = new Composite(shell, SWT.NONE);
        content.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        content.setLayout(new GridLayout(3, false));

        // Path row
        Label pathLabel = new Label(content, SWT.NONE);
        pathLabel.setText("Path:");

        pathText = new Text(content, SWT.BORDER);
        pathText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Button browseButton = new Button(content, SWT.PUSH);
        browseButton.setText("Browse...");
        browseButton.addListener(SWT.Selection, e -> browseForPath());

        // Name row
        Label nameLabel = new Label(content, SWT.NONE);
        nameLabel.setText("Name:");

        nameText = new Text(content, SWT.BORDER);
        GridData nameData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        nameData.horizontalSpan = 2;
        nameText.setLayoutData(nameData);
        nameText.setToolTipText("Display name (optional, defaults to folder name)");

        // System Prompt label
        Label systemLabel = new Label(content, SWT.NONE);
        systemLabel.setText("System Prompt:");
        GridData systemLabelData = new GridData(SWT.LEFT, SWT.TOP, false, false);
        systemLabelData.horizontalSpan = 3;
        systemLabel.setLayoutData(systemLabelData);

        // System Prompt text
        systemPromptText = new Text(content, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        GridData systemData = new GridData(SWT.FILL, SWT.FILL, true, true);
        systemData.horizontalSpan = 3;
        systemData.heightHint = 80;
        systemPromptText.setLayoutData(systemData);
        systemPromptText.setToolTipText("Custom instructions for Claude (passed via --system-prompt)");

        // Initial Prompt label
        Label initialLabel = new Label(content, SWT.NONE);
        initialLabel.setText("Initial Prompt:");
        GridData initialLabelData = new GridData(SWT.LEFT, SWT.TOP, false, false);
        initialLabelData.horizontalSpan = 3;
        initialLabel.setLayoutData(initialLabelData);

        // Initial Prompt text
        initialPromptText = new Text(content, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
        GridData initialData = new GridData(SWT.FILL, SWT.FILL, true, true);
        initialData.horizontalSpan = 3;
        initialData.heightHint = 80;
        initialPromptText.setLayoutData(initialData);
        initialPromptText.setToolTipText("First message sent after Claude Code starts");

        // Populate if editing
        if (existingConfig != null) {
            pathText.setText(existingConfig.path().toString());
            nameText.setText(existingConfig.name() != null ? existingConfig.name() : "");
            systemPromptText.setText(existingConfig.systemPrompt() != null ? existingConfig.systemPrompt() : "");
            initialPromptText.setText(existingConfig.initialPrompt() != null ? existingConfig.initialPrompt() : "");
        }

        // Button bar
        Composite buttonBar = new Composite(shell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        buttonBar.setLayout(new GridLayout(2, true));

        Button okButton = new Button(buttonBar, SWT.PUSH);
        okButton.setText("OK");
        okButton.setLayoutData(new GridData(100, SWT.DEFAULT));
        okButton.addListener(SWT.Selection, e -> handleOk());
        shell.setDefaultButton(okButton);

        Button cancelButton = new Button(buttonBar, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new GridData(100, SWT.DEFAULT));
        cancelButton.addListener(SWT.Selection, e -> shell.close());
    }

    private void browseForPath() {
        DirectoryDialog dialog = new DirectoryDialog(shell);
        dialog.setText("Select Project Directory");
        dialog.setMessage("Choose the project folder");

        String currentPath = pathText.getText().trim();
        if (!currentPath.isEmpty() && Files.isDirectory(Path.of(currentPath))) {
            dialog.setFilterPath(currentPath);
        }

        String selected = dialog.open();
        if (selected != null) {
            pathText.setText(selected);
            // Auto-fill name if empty
            if (nameText.getText().trim().isEmpty()) {
                nameText.setText(Path.of(selected).getFileName().toString());
            }
        }
    }

    private void handleOk() {
        String pathStr = pathText.getText().trim();
        if (pathStr.isEmpty()) {
            MessageBox mb = new MessageBox(shell, SWT.ICON_ERROR | SWT.OK);
            mb.setText("Error");
            mb.setMessage("Path is required.");
            mb.open();
            pathText.setFocus();
            return;
        }

        Path path = Path.of(pathStr);
        if (!Files.isDirectory(path)) {
            MessageBox mb = new MessageBox(shell, SWT.ICON_ERROR | SWT.OK);
            mb.setText("Error");
            mb.setMessage("Path does not exist or is not a directory.");
            mb.open();
            pathText.setFocus();
            return;
        }

        String name = nameText.getText().trim();
        String systemPrompt = systemPromptText.getText();
        String initialPrompt = initialPromptText.getText();

        if (existingConfig != null) {
            // Update existing
            result = new ProjectConfig(
                existingConfig.id(),
                path.toAbsolutePath().normalize().toString(),
                name.isEmpty() ? path.getFileName().toString() : name,
                systemPrompt,
                initialPrompt
            );
        } else {
            // Create new
            result = ProjectConfig.create(path, name, systemPrompt, initialPrompt);
        }

        shell.close();
    }
}
