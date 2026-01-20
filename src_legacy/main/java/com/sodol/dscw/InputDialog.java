package com.sodol.dscw;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

/**
 * Simple input dialog for getting a single text value from the user.
 */
public class InputDialog extends Dialog {

    private String title;
    private String message;
    private String initialValue;
    private String result;

    public InputDialog(Shell parent, String title, String message, String initialValue) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        this.title = title;
        this.message = message;
        this.initialValue = initialValue;
    }

    public String open() {
        Shell parent = getParent();
        Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        shell.setText(title);
        shell.setLayout(new GridLayout(2, false));

        // Message label
        Label label = new Label(shell, SWT.NONE);
        label.setText(message);
        label.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false, 2, 1));

        // Text input
        Text text = new Text(shell, SWT.BORDER);
        text.setText(initialValue != null ? initialValue : "");
        GridData textGd = new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1);
        textGd.widthHint = 250;
        text.setLayoutData(textGd);
        text.selectAll();

        // Button composite for centering
        Composite buttonComp = new Composite(shell, SWT.NONE);
        buttonComp.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, false, 2, 1));
        buttonComp.setLayout(new GridLayout(2, true));

        // OK button
        Button okButton = new Button(buttonComp, SWT.PUSH);
        okButton.setText("OK");
        GridData okGd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        okGd.widthHint = 80;
        okButton.setLayoutData(okGd);
        okButton.addListener(SWT.Selection, e -> {
            result = text.getText();
            shell.close();
        });

        // Cancel button
        Button cancelButton = new Button(buttonComp, SWT.PUSH);
        cancelButton.setText("Cancel");
        GridData cancelGd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        cancelGd.widthHint = 80;
        cancelButton.setLayoutData(cancelGd);
        cancelButton.addListener(SWT.Selection, e -> {
            result = null;
            shell.close();
        });

        // Enter key submits
        text.addListener(SWT.DefaultSelection, e -> {
            result = text.getText();
            shell.close();
        });

        // Escape key cancels
        shell.addListener(SWT.Traverse, e -> {
            if (e.detail == SWT.TRAVERSE_ESCAPE) {
                result = null;
                shell.close();
                e.doit = false;
            }
        });

        shell.setDefaultButton(okButton);
        shell.pack();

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
