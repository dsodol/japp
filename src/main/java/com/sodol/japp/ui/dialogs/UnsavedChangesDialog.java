package com.sodol.japp.ui.dialogs;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

/**
 * Reusable dialog for prompting user about unsaved changes.
 * Features a prominent red "Discard" button for dangerous action visibility.
 *
 * Usage:
 * <pre>
 * UnsavedChangesDialog dialog = new UnsavedChangesDialog(shell, "Document.txt");
 * UnsavedChangesDialog.Result result = dialog.open();
 * switch (result) {
 *     case SAVE -> saveAndClose();
 *     case DISCARD -> closeWithoutSaving();
 *     case CANCEL -> doNothing();
 * }
 * </pre>
 */
public class UnsavedChangesDialog {

    public enum Result { SAVE, DISCARD, CANCEL }

    private final Shell parent;
    private final String documentName;
    private Result result = Result.CANCEL;
    private Color dangerRed;

    public UnsavedChangesDialog(Shell parent, String documentName) {
        this.parent = parent;
        this.documentName = documentName;
    }

    public Result open() {
        Display display = parent.getDisplay();
        Shell dialog = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL);
        dialog.setText("Unsaved Changes");

        // Danger red color (Bootstrap danger: #DC3545)
        dangerRed = new Color(220, 53, 69);

        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 20;
        layout.marginHeight = 20;
        layout.verticalSpacing = 20;
        dialog.setLayout(layout);

        // Message row: icon + text
        Composite messageRow = new Composite(dialog, SWT.NONE);
        messageRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        GridLayout messageLayout = new GridLayout(2, false);
        messageLayout.marginWidth = 0;
        messageLayout.horizontalSpacing = 15;
        messageRow.setLayout(messageLayout);

        Label iconLabel = new Label(messageRow, SWT.NONE);
        iconLabel.setImage(display.getSystemImage(SWT.ICON_WARNING));

        Label messageLabel = new Label(messageRow, SWT.WRAP);
        messageLabel.setText("Save changes to \"" + documentName + "\"?");
        messageLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Button row
        Composite buttonRow = new Composite(dialog, SWT.NONE);
        buttonRow.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        GridLayout buttonLayout = new GridLayout(3, false);
        buttonLayout.marginWidth = 0;
        buttonLayout.horizontalSpacing = 10;
        buttonRow.setLayout(buttonLayout);

        // Save button (default, safest action)
        Button saveBtn = new Button(buttonRow, SWT.PUSH);
        saveBtn.setText("Save");
        GridData saveBtnData = new GridData(SWT.FILL, SWT.CENTER, false, false);
        saveBtnData.widthHint = 80;
        saveBtn.setLayoutData(saveBtnData);
        saveBtn.addListener(SWT.Selection, e -> {
            result = Result.SAVE;
            dialog.close();
        });

        // Discard button (danger, red background)
        Button discardBtn = new Button(buttonRow, SWT.PUSH);
        discardBtn.setText("\u26A0 Discard and Close");
        discardBtn.setBackground(dangerRed);
        discardBtn.setForeground(display.getSystemColor(SWT.COLOR_WHITE));
        GridData discardBtnData = new GridData(SWT.FILL, SWT.CENTER, false, false);
        discardBtnData.widthHint = 150;
        discardBtn.setLayoutData(discardBtnData);
        discardBtn.addListener(SWT.Selection, e -> {
            result = Result.DISCARD;
            dialog.close();
        });

        // Cancel button
        Button cancelBtn = new Button(buttonRow, SWT.PUSH);
        cancelBtn.setText("Cancel");
        GridData cancelBtnData = new GridData(SWT.FILL, SWT.CENTER, false, false);
        cancelBtnData.widthHint = 80;
        cancelBtn.setLayoutData(cancelBtnData);
        cancelBtn.addListener(SWT.Selection, e -> {
            result = Result.CANCEL;
            dialog.close();
        });

        // Escape key closes dialog (same as Cancel)
        dialog.addListener(SWT.Traverse, e -> {
            if (e.detail == SWT.TRAVERSE_ESCAPE) {
                result = Result.CANCEL;
                dialog.close();
                e.doit = false;
            }
        });

        // Pack and center on parent
        dialog.pack();
        Rectangle parentBounds = parent.getBounds();
        Rectangle dialogBounds = dialog.getBounds();
        int x = parentBounds.x + (parentBounds.width - dialogBounds.width) / 2;
        int y = parentBounds.y + (parentBounds.height - dialogBounds.height) / 2;
        dialog.setLocation(x, y);

        // Default focus on Save (safest action)
        saveBtn.setFocus();

        // Open and run modal event loop
        dialog.open();
        while (!dialog.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }

        // Cleanup
        dangerRed.dispose();

        return result;
    }
}
