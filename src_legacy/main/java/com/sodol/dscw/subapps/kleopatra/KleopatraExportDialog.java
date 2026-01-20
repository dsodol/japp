package com.sodol.dscw.subapps.kleopatra;

import com.sodol.dscw.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Dialog for exporting conversation to clipboard.
 * Supports filtering by role (All/My messages/Claude's messages).
 */
public class KleopatraExportDialog extends Dialog {

    private static final DateTimeFormatter EXPORT_TIMESTAMP =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter MSG_TIMESTAMP =
        DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final String[] FILTER_OPTIONS = {"All messages", "My messages", "Claude's messages"};
    private static final int FILTER_ALL = 0;
    private static final int FILTER_USER = 1;
    private static final int FILTER_ASSISTANT = 2;

    protected final App app;

    public App getApp() {
        return app;
    }

    private final List<ChatMessage> messages;
    private StyledText exportText;
    private int currentFilter = FILTER_ALL;

    public KleopatraExportDialog(Shell parent, App app, List<ChatMessage> messages) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.app = app;
        this.messages = messages != null ? messages : new ArrayList<>();
    }

    /**
     * Open the export dialog.
     */
    public void open() {
        Shell parent = getParent();
        Display display = parent.getDisplay();
        Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("Export Conversation (" + messages.size() + " messages)");
        shell.setLayout(new GridLayout(1, false));

        // Filter bar at top
        Composite filterBar = new Composite(shell, SWT.NONE);
        filterBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        filterBar.setLayout(new GridLayout(2, false));

        Label filterLabel = new Label(filterBar, SWT.NONE);
        filterLabel.setText("Show:");

        Combo filterCombo = new Combo(filterBar, SWT.DROP_DOWN | SWT.READ_ONLY);
        filterCombo.setItems(FILTER_OPTIONS);
        filterCombo.select(FILTER_ALL);

        // Export text area
        exportText = new StyledText(shell, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.BORDER | SWT.WRAP);
        GridData textData = new GridData(SWT.FILL, SWT.FILL, true, true);
        textData.widthHint = 600;
        textData.heightHint = 400;
        exportText.setLayoutData(textData);

        // Hide caret
        exportText.setCaret(null);

        // Set monospace font
        Font monoFont = this.getApp().createFont(display, "Consolas", 10, SWT.NORMAL);
        exportText.setFont(monoFont);
        exportText.setBackground(display.getSystemColor(SWT.COLOR_WHITE));

        // Initial content
        updateContent();

        // Filter change listener
        filterCombo.addListener(SWT.Selection, e -> {
            currentFilter = filterCombo.getSelectionIndex();
            updateContent();
        });

        // Button area
        Composite buttonComp = new Composite(shell, SWT.NONE);
        buttonComp.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        buttonComp.setLayout(new GridLayout(2, false));

        // Copy button
        Button copyButton = new Button(buttonComp, SWT.PUSH);
        copyButton.setText("Copy All");
        GridData copyData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        copyData.widthHint = 80;
        copyButton.setLayoutData(copyData);
        copyButton.addListener(SWT.Selection, e -> {
            Clipboard clipboard = new Clipboard(display);
            TextTransfer textTransfer = TextTransfer.getInstance();
            clipboard.setContents(new Object[]{exportText.getText()}, new Transfer[]{textTransfer});
            clipboard.dispose();
        });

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
        shell.setMinimumSize(500, 400);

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

    /**
     * Update the export text based on current filter.
     */
    private void updateContent() {
        StringBuilder sb = new StringBuilder();

        // Header
        sb.append("=== Kleopatra Conversation Export ===\n");
        sb.append("Exported: ").append(LocalDateTime.now().format(EXPORT_TIMESTAMP)).append("\n");
        sb.append("\n---\n\n");

        // Filter messages
        List<ChatMessage> filtered = new ArrayList<>();
        for (ChatMessage msg : messages) {
            boolean include = switch (currentFilter) {
                case FILTER_USER -> "user".equals(msg.role());
                case FILTER_ASSISTANT -> "assistant".equals(msg.role());
                default -> true; // FILTER_ALL
            };
            if (include) {
                filtered.add(msg);
            }
        }

        if (filtered.isEmpty()) {
            sb.append("No messages");
            if (currentFilter != FILTER_ALL) {
                sb.append(" for selected filter");
            }
            sb.append(".\n");
        } else {
            for (int i = 0; i < filtered.size(); i++) {
                ChatMessage msg = filtered.get(i);

                if (i > 0) {
                    sb.append("\n");
                }

                // Timestamp and role
                LocalDateTime time = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(msg.timestamp()), ZoneId.systemDefault());
                String roleLabel = "user".equals(msg.role()) ? "You" : "Claude";

                sb.append("[").append(time.format(MSG_TIMESTAMP)).append("] ");
                sb.append(roleLabel).append(":\n");
                sb.append(msg.content()).append("\n");
            }
        }

        sb.append("\n---\n");

        exportText.setText(sb.toString());
    }
}
