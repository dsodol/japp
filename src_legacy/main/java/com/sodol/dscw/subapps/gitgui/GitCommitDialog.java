package com.sodol.dscw.subapps.gitgui;

import com.sodol.dscw.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.*;
import org.eclipse.swt.widgets.*;

/**
 * Dialog to enter a commit message.
 */
public class GitCommitDialog extends Dialog {

    protected final App app;

    public App getApp() {
        return app;
    }

    private String result;
    private Text messageText;

    public GitCommitDialog(Shell parent, App app) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.app = app;
        setText("Commit Changes");
    }

    /**
     * Open the dialog and return the commit message.
     * @return The commit message, or null if cancelled.
     */
    public String open() {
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

        // Label
        Label label = new Label(shell, SWT.NONE);
        label.setText("Commit message:");
        label.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        // Multi-line text area
        messageText = new Text(shell, SWT.BORDER | SWT.MULTI | SWT.V_SCROLL | SWT.WRAP);
        messageText.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        Font font = this.getApp().getAppFont();
        if (font != null) {
            messageText.setFont(font);
        }

        // Button bar
        Composite buttonBar = new Composite(shell, SWT.NONE);
        buttonBar.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        RowLayout rowLayout = new RowLayout(SWT.HORIZONTAL);
        rowLayout.spacing = 8;
        buttonBar.setLayout(rowLayout);

        Button okButton = new Button(buttonBar, SWT.PUSH);
        okButton.setText("Commit");
        okButton.setLayoutData(new RowData(80, SWT.DEFAULT));
        okButton.addListener(SWT.Selection, e -> {
            result = messageText.getText().trim();
            shell.close();
        });

        Button cancelButton = new Button(buttonBar, SWT.PUSH);
        cancelButton.setText("Cancel");
        cancelButton.setLayoutData(new RowData(80, SWT.DEFAULT));
        cancelButton.addListener(SWT.Selection, e -> {
            result = null;
            shell.close();
        });

        // Set default button
        shell.setDefaultButton(okButton);

        // Focus on text area
        messageText.setFocus();
    }
}
