package com.sodol.japp.subapps.versioner_control_center;

import com.sodol.japp.versioner.shared.FileRoot;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.layout.RowLayout;
import org.eclipse.swt.widgets.*;

/**
 * Modal dialog for adding or editing a file root.
 * Returns null if cancelled, otherwise returns the edited FileRoot.
 */
public class FileRootEditDialog extends Dialog {

    private FileRoot result;
    private final FileRoot initial;

    private Text nameText;
    private Text descriptionText;
    private Text ignoreText;

    /**
     * Create a dialog for adding or editing a file root.
     * @param parent Parent shell
     * @param initial Existing root to edit, or null for add mode
     */
    public FileRootEditDialog(Shell parent, FileRoot initial) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.initial = initial;
    }

    /**
     * Open the dialog and block until closed.
     * @return The edited FileRoot, or null if cancelled
     */
    public FileRoot open() {
        Shell parent = getParent();
        Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText(initial == null ? "Add File Root" : "Edit File Root");
        shell.setLayout(new GridLayout(2, false));

        // Name row
        Label nameLabel = new Label(shell, SWT.NONE);
        nameLabel.setText("Name:");

        nameText = new Text(shell, SWT.BORDER);
        nameText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        nameText.setTextLimit(50);
        if (initial != null && initial.getName() != null) {
            nameText.setText(initial.getName());
        }

        // Description row
        Label descLabel = new Label(shell, SWT.NONE);
        descLabel.setText("Description:");
        descLabel.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));

        descriptionText = new Text(shell, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.WRAP);
        GridData descGd = new GridData(SWT.FILL, SWT.FILL, true, true);
        descGd.heightHint = 60;
        descriptionText.setLayoutData(descGd);
        if (initial != null && initial.getDescription() != null) {
            descriptionText.setText(initial.getDescription());
        }

        // Ignore patterns row
        Label ignoreLabel = new Label(shell, SWT.NONE);
        ignoreLabel.setText("Ignore patterns:");
        ignoreLabel.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));

        ignoreText = new Text(shell, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.WRAP);
        GridData ignoreGd = new GridData(SWT.FILL, SWT.FILL, true, true);
        ignoreGd.heightHint = 60;
        ignoreText.setLayoutData(ignoreGd);
        if (initial != null && initial.getIgnore() != null) {
            ignoreText.setText(initial.getIgnore());
        }

        // Hint label
        Label hintLabel = new Label(shell, SWT.NONE);
        hintLabel.setText("");
        Label hintText = new Label(shell, SWT.NONE);
        hintText.setText("Comma-separated: *.tmp, .git/, node_modules/");
        hintText.setForeground(shell.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));

        // Button row
        Composite buttonBar = new Composite(shell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false, 2, 1));
        buttonBar.setLayout(new RowLayout(SWT.HORIZONTAL));

        Button okBtn = new Button(buttonBar, SWT.PUSH);
        okBtn.setText("OK");
        okBtn.addListener(SWT.Selection, e -> {
            String name = nameText.getText().trim();

            if (name.isEmpty()) {
                MessageBox mb = new MessageBox(shell, SWT.ICON_WARNING | SWT.OK);
                mb.setText("Validation Error");
                mb.setMessage("Name cannot be empty.");
                mb.open();
                return;
            }

            result = new FileRoot();
            if (initial != null) {
                result.setId(initial.getId());
                result.setCreatedAt(initial.getCreatedAt());
            }
            result.setName(name);
            result.setDescription(descriptionText.getText().trim());
            result.setIgnore(ignoreText.getText().trim());

            shell.close();
        });

        Button cancelBtn = new Button(buttonBar, SWT.PUSH);
        cancelBtn.setText("Cancel");
        cancelBtn.addListener(SWT.Selection, e -> shell.close());

        shell.setDefaultButton(okBtn);
        shell.setSize(450, 350);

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
