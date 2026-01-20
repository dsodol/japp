package com.sodol.dscw.subapps.defaultsubapp.snippets;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/**
 * Dialog for adding or editing a snippet.
 */
public class SnippetDialog extends Dialog {

    private String title;
    private String content;
    private boolean confirmed = false;

    public SnippetDialog(Shell parent) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
    }

    /**
     * Open the dialog for adding a new snippet.
     * @return Snippet if OK was pressed, null if cancelled
     */
    public Snippet openForAdd() {
        return open("Add Snippet", "", "");
    }

    /**
     * Open the dialog for editing an existing snippet.
     * @param snippet The snippet to edit
     * @return Updated snippet if OK was pressed, null if cancelled
     */
    public Snippet openForEdit(Snippet snippet) {
        Snippet result = open("Edit Snippet",
            snippet.getTitle() != null ? snippet.getTitle() : "",
            snippet.getContent());
        if (result != null) {
            result.setId(snippet.getId());
            result.setCreatedAt(snippet.getCreatedAt());
            result.setOrder(snippet.getOrder());
        }
        return result;
    }

    private Snippet open(String dialogTitle, String initialTitle, String initialContent) {
        Shell parent = getParent();
        Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText(dialogTitle);
        shell.setLayout(new GridLayout(2, false));

        // Title label and field
        Label titleLabel = new Label(shell, SWT.NONE);
        titleLabel.setText("Title (optional):");
        titleLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        Text titleText = new Text(shell, SWT.BORDER);
        titleText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        titleText.setText(initialTitle);

        // Content label
        Label contentLabel = new Label(shell, SWT.NONE);
        contentLabel.setText("Content:");
        contentLabel.setLayoutData(new GridData(SWT.LEFT, SWT.TOP, false, false));

        // Content field (multi-line)
        Text contentText = new Text(shell, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.WRAP);
        GridData contentData = new GridData(SWT.FILL, SWT.FILL, true, true);
        contentData.heightHint = 150;
        contentData.widthHint = 400;
        contentText.setLayoutData(contentData);
        contentText.setText(initialContent);

        // Button composite
        Composite buttonComp = new Composite(shell, SWT.NONE);
        GridData buttonData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        buttonData.horizontalSpan = 2;
        buttonComp.setLayoutData(buttonData);
        buttonComp.setLayout(new GridLayout(2, true));

        // OK button
        Button okButton = new Button(buttonComp, SWT.PUSH);
        okButton.setText("OK");
        GridData okData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        okData.widthHint = 80;
        okButton.setLayoutData(okData);
        okButton.setEnabled(!initialContent.isEmpty());
        okButton.addListener(SWT.Selection, e -> {
            title = titleText.getText().trim();
            content = contentText.getText();
            confirmed = true;
            shell.close();
        });

        // Cancel button
        Button cancelButton = new Button(buttonComp, SWT.PUSH);
        cancelButton.setText("Cancel");
        GridData cancelData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        cancelData.widthHint = 80;
        cancelButton.setLayoutData(cancelData);
        cancelButton.addListener(SWT.Selection, e -> {
            confirmed = false;
            shell.close();
        });

        // Update OK button state when content changes
        contentText.addModifyListener(e -> {
            okButton.setEnabled(!contentText.getText().isEmpty());
        });

        // Set default button
        shell.setDefaultButton(okButton);

        // Size and center on parent
        shell.pack();
        shell.setMinimumSize(shell.getSize());

        Rectangle parentBounds = parent.getBounds();
        Rectangle shellBounds = shell.getBounds();
        int x = parentBounds.x + (parentBounds.width - shellBounds.width) / 2;
        int y = parentBounds.y + (parentBounds.height - shellBounds.height) / 2;
        shell.setLocation(x, y);

        // Open and run event loop
        shell.open();
        Display display = parent.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }

        if (confirmed) {
            return new Snippet(title.isEmpty() ? null : title, content);
        }
        return null;
    }
}
