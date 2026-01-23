package com.sodol.japp.subapps.versioner_control_center;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

/**
 * Simple dialog for text input.
 * Returns the entered text, or null if cancelled.
 */
public class InputDialog {

    private final Shell parent;
    private final String title;
    private final String message;
    private final String initialValue;
    private String result;

    public InputDialog(Shell parent, String title, String message, String initialValue) {
        this.parent = parent;
        this.title = title;
        this.message = message;
        this.initialValue = initialValue != null ? initialValue : "";
    }

    public String open() {
        Shell dialog = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        dialog.setText(title);
        dialog.setLayout(new GridLayout(2, false));

        // Message label
        Label label = new Label(dialog, SWT.NONE);
        label.setText(message);
        label.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));

        // Text input
        Text text = new Text(dialog, SWT.BORDER);
        text.setText(initialValue);
        GridData textGd = new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1);
        textGd.widthHint = 300;
        text.setLayoutData(textGd);
        text.selectAll();

        // Buttons
        Composite buttonBar = new Composite(dialog, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false, 2, 1));
        buttonBar.setLayout(new GridLayout(2, true));

        Button okButton = new Button(buttonBar, SWT.PUSH);
        okButton.setText("OK");
        okButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        okButton.addListener(SWT.Selection, e -> {
            result = text.getText();
            dialog.close();
        });

        Button cancelButton = new Button(buttonBar, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        cancelButton.addListener(SWT.Selection, e -> {
            result = null;
            dialog.close();
        });

        // Enter key triggers OK
        text.addListener(SWT.DefaultSelection, e -> {
            result = text.getText();
            dialog.close();
        });

        // Escape key triggers Cancel
        dialog.addListener(SWT.Traverse, e -> {
            if (e.detail == SWT.TRAVERSE_ESCAPE) {
                result = null;
                dialog.close();
                e.doit = false;
            }
        });

        dialog.setDefaultButton(okButton);
        dialog.pack();

        // Center on parent
        if (parent != null) {
            int x = parent.getBounds().x + (parent.getBounds().width - dialog.getBounds().width) / 2;
            int y = parent.getBounds().y + (parent.getBounds().height - dialog.getBounds().height) / 2;
            dialog.setLocation(x, y);
        }

        dialog.open();

        Display display = parent.getDisplay();
        while (!dialog.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }

        return result;
    }
}
