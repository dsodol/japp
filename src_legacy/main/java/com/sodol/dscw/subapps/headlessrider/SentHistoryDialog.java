package com.sodol.dscw.subapps.headlessrider;

import com.sodol.dscw.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Dialog showing the history of sent messages.
 * Copied from ClaudeFrame's HistoryDialog pattern.
 */
public class SentHistoryDialog extends Dialog {

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    protected final App app;

    public App getApp() {
        return app;
    }

    /**
     * Represents a single history entry.
     */
    public static class HistoryEntry {
        private final LocalDateTime timestamp;
        private final String message;

        public HistoryEntry(String message) {
            this.timestamp = LocalDateTime.now();
            this.message = message;
        }

        public LocalDateTime getTimestamp() {
            return timestamp;
        }

        public String getMessage() {
            return message;
        }

        @Override
        public String toString() {
            return "[" + timestamp.format(TIMESTAMP_FORMAT) + "]\n" + message;
        }
    }

    private final List<HistoryEntry> history;

    public SentHistoryDialog(Shell parent, App app, List<HistoryEntry> history) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.app = app;
        this.history = history;
    }

    /**
     * Open the history dialog.
     */
    public void open() {
        Shell parent = getParent();
        Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("Sent Message History");
        shell.setLayout(new GridLayout(1, false));

        // History text area
        StyledText historyText = new StyledText(shell, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.BORDER | SWT.WRAP);
        GridData textData = new GridData(SWT.FILL, SWT.FILL, true, true);
        textData.widthHint = 500;
        textData.heightHint = 400;
        historyText.setLayoutData(textData);

        // Hide caret
        historyText.setCaret(null);

        // Set monospace font
        Display display = parent.getDisplay();
        Font monoFont = this.getApp().createFont(display, "Consolas", 10, SWT.NORMAL);
        historyText.setFont(monoFont);
        historyText.setBackground(display.getSystemColor(SWT.COLOR_WHITE));

        // Populate with history
        StringBuilder sb = new StringBuilder();
        if (history.isEmpty()) {
            sb.append("No messages sent yet.");
        } else {
            for (int i = 0; i < history.size(); i++) {
                if (i > 0) {
                    sb.append("\n\n---\n\n");
                }
                sb.append(history.get(i).toString());
            }
        }
        historyText.setText(sb.toString());

        // Button area
        Composite buttonComp = new Composite(shell, SWT.NONE);
        buttonComp.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        buttonComp.setLayout(new GridLayout(1, false));

        // Close button
        Button closeButton = new Button(buttonComp, SWT.PUSH);
        closeButton.setText("Close");
        GridData closeData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        closeData.widthHint = 80;
        closeButton.setLayoutData(closeData);
        closeButton.addListener(SWT.Selection, e -> shell.close());

        shell.setDefaultButton(closeButton);

        // Dispose font on close
        shell.addDisposeListener(e -> {
            if (monoFont != null && !monoFont.isDisposed()) {
                monoFont.dispose();
            }
        });

        // Size and center on parent
        shell.pack();
        shell.setMinimumSize(400, 300);

        Rectangle parentBounds = parent.getBounds();
        Rectangle shellBounds = shell.getBounds();
        int x = parentBounds.x + (parentBounds.width - shellBounds.width) / 2;
        int y = parentBounds.y + (parentBounds.height - shellBounds.height) / 2;
        shell.setLocation(x, y);

        // Open and run event loop
        shell.open();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
    }
}
